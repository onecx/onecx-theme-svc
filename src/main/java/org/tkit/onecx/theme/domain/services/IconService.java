package org.tkit.onecx.theme.domain.services;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import org.tkit.onecx.theme.domain.daos.IconDAO;
import org.tkit.onecx.theme.domain.daos.IconSetDAO;
import org.tkit.onecx.theme.domain.models.Icon;
import org.tkit.onecx.theme.domain.models.IconSet;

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
     * Creates or refreshes the iconset with the prefix of the uploaded data and creates the icons which do not exist yet
     * for that prefix. Existing icons (e.g. locked ones) are not changed.
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public void createIcons(byte[] iconSetData, String refId) throws IOException {

        ObjectMapper mapper = new ObjectMapper();
        var jsonData = mapper.readTree(iconSetData);
        String prefix = jsonData.get("prefix").asText();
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
        iconSet.setIconCount(info.path("total").asInt(icons.size()));

        var existingNames = iconDAO.findIconNamesByRefIdAndPrefix(refId, prefix);
        var version = iconSet.getVersion();
        var iconListToCreate = new ArrayList<Icon>();

        icons.forEachEntry((iconName, jsonNode) -> {
            var name = prefix + ":" + iconName;
            if (!existingNames.contains(name)) {
                Icon iconToCreate = newIcon(name, refId, prefix, version);
                iconToCreate.setBody(jsonNode.get("body").asText());
                iconListToCreate.add(iconToCreate);
            }
        });
        if (aliases != null) {
            aliases.forEachEntry((alias, jsonNode) -> {
                var name = prefix + ":" + alias;
                if (!existingNames.contains(name)) {
                    Icon iconToCreate = newIcon(name, refId, prefix, version);
                    iconToCreate.setParent(prefix + ":" + jsonNode.get("parent").asText());
                    iconListToCreate.add(iconToCreate);
                }
            });
        }

        if (isNew) {
            iconSetDAO.create(iconSet);
        } else {
            iconSetDAO.update(iconSet);
        }
        iconDAO.create(iconListToCreate);
        log.info("Iconset '{}' of '{}' {}, {} icon(s) created", prefix, refId, isNew ? "created" : "refreshed",
                iconListToCreate.size());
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

    @Transactional(Transactional.TxType.REQUIRED)
    public void deleteIconSetByRefIdAndPrefix(String refId, String prefix) {
        var iconSet = iconSetDAO.findByPrefixAndRefId(prefix, refId);
        // the icons only weakly reference the iconset by prefix, so they are not removed by the database, locked icons are kept
        iconDAO.deleteQueryByRefIdAndPrefix(refId, prefix);
        iconSetDAO.delete(iconSet);
    }

}
