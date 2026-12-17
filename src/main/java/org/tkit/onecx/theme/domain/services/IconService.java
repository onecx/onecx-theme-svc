package org.tkit.onecx.theme.domain.services;

import java.io.IOException;
import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

import org.eclipse.microprofile.rest.client.inject.RestClient;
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

    @Inject
    @RestClient
    IconSetDownloader iconSetDownloader;

    /**
     * Creates or refreshes the iconset with the prefix of the uploaded data and
     * creates the icons which do not exist yet
     * for that prefix. Existing icons (e.g. locked ones) are not changed.
     *
     * @return the created or refreshed iconset
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public IconSet createIcons(byte[] iconSetData, String refId) throws IOException {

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
        var info = jsonData.get("info");

        var iconSet = iconSetDAO.findOptionalByPrefixAndRefId(prefix, refId);
        var isNew = iconSet == null;
        if (isNew) {
            iconSet = new IconSet();
            iconSet.setPrefix(prefix);
            iconSet.setRefId(refId);
        }
        iconSet.setName(info != null ? info.path("name").asText() : null);
        iconSet.setVersion(info != null ? info.path("version").asText() : null);
        iconSet.setWidth(numberOrNull(jsonData.path("width")));
        iconSet.setHeight(numberOrNull(jsonData.path("height")));
        iconSet.setInfo(info != null && info.isObject() ? info.toString() : null);
        // only set when the upload succeeds, so an invalid payload leaves importDate
        // untouched
        var importDate = LocalDateTime.now();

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
        iconSet.setImportDate(importDate);
        if (isNew) {
            iconSetDAO.create(iconSet);
        } else {
            iconSetDAO.update(iconSet);
        }
        iconDAO.create(iconListToCreate);
        log.info("Iconset '{}' of '{}' {}, {} icon(s) created", prefix, refId, isNew ? "created" : "refreshed",
                iconListToCreate.size());
        return iconSet;
    }

    /**
     * Downloads the iconset from the given url and creates or refreshes it like an
     * upload does. The iconset is only
     * imported if no iconset of the refId was imported from a url before.
     *
     * @return the created or refreshed iconset with its source url set
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public IconSet importIconSet(String refId, String url) throws IOException {
        var iconSetData = download(url, refId);
        readPrefix(iconSetData, url);
        var alreadyImported = iconSetDAO.findByRefId(refId).stream()
                .anyMatch(iconSet -> iconSet.getSourceUrl() != null);
        if (alreadyImported) {
            throw new ConstraintException(
                    "The iconsets of '" + refId + "' are already imported from a source url",
                    ErrorKeys.SOURCE_URL_ALREADY_SET, null);
        }
        var iconSet = createIcons(iconSetData, refId);
        iconSet.setSourceUrl(url);
        return iconSetDAO.update(iconSet);
    }

    /**
     * Reloads the iconset of the refId which was imported from a url: downloads the
     * data, creates the icons which
     * do not exist yet, deletes the icons which are neither locked nor part of the
     * downloaded data and updates the
     * iconset. If the downloaded iconset has the same version as the stored one and
     * contains exactly the names
     * of the non-locked icons, the icons are kept and only the iconset is updated.
     * Nothing is changed if the download
     * or the parsing fails.
     *
     * @return the reloaded iconset or empty if the refId has no iconset
     */
    @Transactional(Transactional.TxType.REQUIRED)
    public Optional<IconSet> reloadIconSet(String refId) throws IOException {
        var iconSets = iconSetDAO.findByRefId(refId);
        if (iconSets.isEmpty()) {
            return Optional.empty();
        }
        var iconSet = iconSets.stream().filter(set -> set.getSourceUrl() != null).findFirst()
                .orElseThrow(() -> new ConstraintException(
                        "The iconsets of '" + refId + "' have no source url", ErrorKeys.SOURCE_URL_MISSING, null));
        var url = iconSet.getSourceUrl();
        var iconSetData = download(url, refId);
        var prefix = readPrefix(iconSetData, url);
        if (!prefix.equals(iconSet.getPrefix())) {
            throw new ConstraintException(
                    "The iconset data of '" + url + "' has the prefix '" + prefix + "' instead of '"
                            + iconSet.getPrefix() + "'",
                    ErrorKeys.ICONSET_PREFIX_MISMATCH, null);
        }
        var jsonData = new ObjectMapper().readTree(iconSetData);
        var info = jsonData.get("info");
        var version = info != null ? info.path("version").asText(null) : null;
        if (Objects.equals(version, iconSet.getVersion()) && hasSameIconNames(jsonData, prefix, iconSet.getRefId())) {
            log.info("Iconset '{}' of '{}' is unchanged in version '{}', only the iconset is refreshed", prefix,
                    refId, version);
            iconSet.setImportDate(LocalDateTime.now());
            return Optional.of(iconSetDAO.update(iconSet));
        }
        iconDAO.deleteQueryByRefIdAndPrefix(refId, prefix);
        // only the locked icons exist now, so createIcons does not recreate them
        return Optional.of(createIcons(iconSetData, refId));
    }

    /**
     * Returns whether the icon data contains exactly the names of the non-locked
     * icons of the iconset. The
     * names are compared to detect a changed icon set of an unchanged version,
     * changed contents of unchanged
     * names are not detected.
     */
    private boolean hasSameIconNames(JsonNode jsonData, String prefix, String refId) {
        var uploadedNames = new HashSet<String>();
        var icons = jsonData.get("icons");
        if (icons != null) {
            icons.fieldNames().forEachRemaining(iconName -> uploadedNames.add(prefix + ":" + iconName));
        }
        var aliases = jsonData.get("aliases");
        if (aliases != null) {
            aliases.fieldNames().forEachRemaining(alias -> uploadedNames.add(prefix + ":" + alias));
        }
        return iconDAO.findIconNamesByRefIdAndPrefixAndNotLocked(refId, prefix).equals(uploadedNames);
    }

    private static String readPrefix(byte[] iconSetData, String url) {
        JsonNode prefixNode;
        try {
            prefixNode = new ObjectMapper().readTree(iconSetData).get("prefix");
        } catch (IOException e) {
            throw new ConstraintException("The iconset data of '" + url + "' is not valid JSON",
                    ErrorKeys.ICONSET_INVALID_DATA, null);
        }
        if (prefixNode == null || !prefixNode.isTextual()) {
            throw new ConstraintException("The iconset data of '" + url + "' contains no prefix",
                    ErrorKeys.ICONSET_MISSING_PREFIX, null);
        }
        return prefixNode.asText();
    }

    /**
     * Downloads the resource of the given url, a non-2xx response or an error
     * causes a
     * {@link ConstraintException} with the error key
     * {@link ErrorKeys#ICONSET_DOWNLOAD_FAILED}.
     */
    private byte[] download(String url, String refId) {
        try (var response = iconSetDownloader.download(URI.create(url))) {
            if (response.getStatus() != 200) {
                throw new IOException("The url '" + url + "' returned the status " + response.getStatus());
            }
            return response.readEntity(byte[].class);
        } catch (IOException | RuntimeException e) {
            throw downloadFailed(url, e);
        }
    }

    private static ConstraintException downloadFailed(String url, Exception cause) {
        log.error("Error downloading the iconset from '{}': {}", url, cause.getMessage());
        return new ConstraintException("The iconset could not be downloaded from '" + url + "'",
                ErrorKeys.ICONSET_DOWNLOAD_FAILED, cause);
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
        ICONSET_MISSING_PREFIX,
        ICONSET_INVALID_DATA,
        ICONSET_DOWNLOAD_FAILED,
        SOURCE_URL_ALREADY_SET,
        SOURCE_URL_MISSING,
        ICONSET_PREFIX_MISMATCH
    }

}
