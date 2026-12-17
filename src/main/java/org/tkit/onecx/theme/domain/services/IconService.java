package org.tkit.onecx.theme.domain.services;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import org.tkit.onecx.theme.domain.daos.IconDAO;
import org.tkit.onecx.theme.domain.daos.IconSetDAO;
import org.tkit.onecx.theme.domain.models.Icon;
import org.tkit.onecx.theme.domain.models.IconSet;
import org.tkit.quarkus.jpa.exceptions.ConstraintException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

@ApplicationScoped
@Slf4j
public class IconService {

    @Inject
    IconDAO iconDAO;

    @Inject
    IconSetDAO iconSetDAO;

    /**
     * Creates or refreshes the iconset with the prefix of the uploaded data and
     * creates the icons which do not exist yet
     * for that prefix. Existing icons (e.g. locked ones) are not changed.
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public void createIcons(byte[] iconSetData, String refId) throws IOException {

        ObjectMapper mapper = new ObjectMapper();
        var jsonData = mapper.readTree(iconSetData);
        var prefixNode = jsonData.get("prefix");
        if (prefixNode == null || !prefixNode.isTextual()) {
            throw new ConstraintException("The uploaded iconset data contains no prefix",
                    ErrorKeys.ICONSET_MISSING_PREFIX, null);
        }
        String prefix = prefixNode.asText();
        var aliases = jsonData.get("aliases");
        var icons = jsonData.get("icons");
        var info = jsonData.path("info");

        var iconSet = iconSetDAO.findOptionalByPrefixAndRefId(prefix, refId);
        var isNew = iconSet == null;
        if (isNew) {
            iconSet = new IconSet();
            iconSet.setPrefix(prefix);
            iconSet.setRefId(refId);
        }
        iconSet.setName(info.path("name").asText());
        iconSet.setVersion(info.path("version").asText());
        iconSet.setWidth(numberOrNull(jsonData.path("width")));
        iconSet.setHeight(numberOrNull(jsonData.path("height")));
        iconSet.setInfo(info.isObject() ? info.toString() : null);

        var existingNames = iconDAO.findIconNamesByRefIdAndPrefix(refId, prefix);
        var version = iconSet.getVersion();
        var defaultWidth = iconSet.getWidth();
        var defaultHeight = iconSet.getHeight();
        var iconListToCreate = new ArrayList<Icon>();

        icons.forEachEntry((iconName, jsonNode) -> {
            var name = prefix + ":" + iconName;
            if (!existingNames.contains(name)) {
                Icon iconToCreate = newIcon(name, refId, prefix, version);
                setSize(iconToCreate, jsonNode, defaultWidth, defaultHeight);
                iconToCreate.setBody(jsonNode.get("body").asText());
                iconListToCreate.add(iconToCreate);
            }
        });
        if (aliases != null) {
            aliases.forEachEntry((alias, jsonNode) -> {
                var name = prefix + ":" + alias;
                if (!existingNames.contains(name)) {
                    Icon iconToCreate = newIcon(name, refId, prefix, version);
                    setSize(iconToCreate, jsonNode, defaultWidth, defaultHeight);
                    iconToCreate.setParent(prefix + ":" + jsonNode.get("parent").asText());
                    iconListToCreate.add(iconToCreate);
                }
            });
        }

        // existing icons are kept, so the count is not the one of the uploaded data
        iconSet.setIconCount(existingNames.size() + iconListToCreate.size());
        if (isNew) {
            iconSetDAO.create(iconSet);
        } else {
            iconSetDAO.update(iconSet);
        }
        iconDAO.create(iconListToCreate);
        log.info("Iconset '{}' of '{}' {}, {} icon(s) created", prefix, refId, isNew ? "created" : "refreshed",
                iconListToCreate.size());
    }

    /** Returns the number of the node if it contains a number, otherwise null. */
    private static Double numberOrNull(JsonNode node) {
        return node.isNumber() ? node.asDouble() : null;
    }

    /**
     * Width and height of the icon data, if missing the ones of the iconset are
     * used.
     */
    private static void setSize(Icon icon, JsonNode node, Double defaultWidth, Double defaultHeight) {
        var width = numberOrNull(node.path("width"));
        var height = numberOrNull(node.path("height"));
        icon.setWidth(width != null ? width : defaultWidth);
        icon.setHeight(height != null ? height : defaultHeight);
    }

    private static Icon newIcon(String name, String refId, String prefix, String version) {
        Icon icon = new Icon();
        icon.setName(name);
        icon.setType("SVG");
        icon.setRefId(refId);
        icon.setPrefix(prefix);
        icon.setVersion(version);
        return icon;
    }

    public List<Icon> resolveAliases(List<Icon> icons) {
        List<Icon> resolvedIcons = new ArrayList<>();
        for (Icon icon : icons) {
            if (icon.getParent() != null) {
                Icon resolvedParent = resolveParentRecursively(icon.getParent(), icon.getRefId());
                if (resolvedParent != null) {
                    icon.setBody(resolvedParent.getBody());
                    icon.setParent(resolvedParent.getName());
                    resolvedIcons.add(icon);
                } else {
                    log.warn("Parent icon '{}' not found for icon '{}' with refId '{}'. Icon will be removed.",
                            icon.getParent(), icon.getName(), icon.getRefId());
                }
            } else {
                resolvedIcons.add(icon);
            }
        }
        return resolvedIcons;
    }

    private Icon resolveParentRecursively(String parentName, String refId) {
        Icon parent = iconDAO.findByNameAndRefId(parentName, refId);
        if (parent == null) {
            return null;
        }
        if (parent.getParent() != null) {
            return resolveParentRecursively(parent.getParent(), refId);
        }
        return parent;
    }

    /**
     * Deletes the icons of the iconset except the locked ones. The iconset is
     * deleted only if no icon remains, otherwise its
     * icon count is updated.
     *
     * @return the remaining iconset or empty if it was deleted
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public Optional<IconSet> deleteIconSetByRefIdAndPrefix(String refId, String prefix) {
        var iconSet = iconSetDAO.findByPrefixAndRefId(prefix, refId);
        // the icons only weakly reference the iconset by prefix, so they are not
        // removed by the database
        iconDAO.deleteQueryByRefIdAndPrefix(refId, prefix);
        var remaining = iconDAO.countByRefIdAndPrefix(refId, prefix);
        if (remaining == 0) {
            iconSetDAO.delete(iconSet);
            return Optional.empty();
        }
        iconSet.setIconCount(remaining);
        return Optional.of(iconSetDAO.update(iconSet));
    }

    /**
     * Updates the icon and the icon count of the iconsets, if the prefix of the
     * icon is changed.
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public void updateIcon(Icon icon, String previousPrefix) {
        iconDAO.update(icon);
        if (!Objects.equals(previousPrefix, icon.getPrefix())) {
            updateIconCount(icon.getRefId(), previousPrefix);
            updateIconCount(icon.getRefId(), icon.getPrefix());
        }
    }

    /** Deletes the icon and updates the icon count of its iconset. */
    @Transactional(Transactional.TxType.REQUIRED)
    public void deleteIcon(Icon icon) {
        iconDAO.deleteQueryById(icon.getId());
        updateIconCount(icon.getRefId(), icon.getPrefix());
    }

    /**
     * Sets the icon count of the iconset to the number of its icons, nothing
     * happens if the iconset does not exist.
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public void updateIconCount(String refId, String prefix) {
        if (prefix == null) {
            return;
        }
        var iconSet = iconSetDAO.findOptionalByPrefixAndRefId(prefix, refId);
        if (iconSet != null) {
            iconSet.setIconCount(iconDAO.countByRefIdAndPrefix(refId, prefix));
            iconSetDAO.update(iconSet);
        }
    }

    public enum ErrorKeys {
        ICONSET_CONTAINS_LOCKED_ICONS,
        ICONSET_MISSING_PREFIX
    }

}
