package org.tkit.onecx.theme.rs.internal.controllers;

import static io.restassured.RestAssured.given;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static jakarta.ws.rs.core.Response.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.security.test.GenerateKeycloakClient;
import org.tkit.quarkus.test.WithDBData;

import gen.org.tkit.onecx.theme.rs.icon.internal.model.DeleteIconSetResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.GetIconSetsResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconSetDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.UpdateIconDTO;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Every test uses its own refId, because the created icons are not removed between the tests.
 */
@QuarkusTest
@TestHTTPEndpoint(IconRestController.class)
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write", "ocx-th:delete" })
class IconRestControllerUpdateTest extends AbstractTest {

    private static final File FILE = new File(
            Objects.requireNonNull(IconRestControllerUpdateTest.class.getResource("/iconsets/mdi-test-iconset.json"))
                    .getFile());

    @Test
    void updateIcon_Test() {
        var refId = "updTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        var update = new UpdateIconDTO();
        update.setName("mdi:abacus-new");
        update.setLocked(true);
        update(refId, icon.getId(), update).statusCode(NO_CONTENT.getStatusCode());

        var updated = findIcon(refId, "mdi:abacus-new");
        assertThat(updated.getId()).isEqualTo(icon.getId());
        assertThat(updated.getLocked()).isTrue();
        assertThat(updated.getPrefix()).isEqualTo("mdi");
        assertThat(search(refId, new IconCriteriaDTO())).hasSize(5);
    }

    @Test
    void updateIcon_allFields_Test() {
        var refId = "updAllTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        var update = new UpdateIconDTO();
        update.setModificationCount(icon.getModificationCount());
        update.setName("mdi:abacus2");
        update.setType("PNG");
        update.setPrefix("mdi");
        update.setVersion("1.2.3");
        update.setLocked(true);
        update.setParent("mdi:ab-testing");
        update(refId, icon.getId(), update).statusCode(NO_CONTENT.getStatusCode());

        var updated = findIcon(refId, "mdi:abacus2");
        assertThat(updated.getType()).isEqualTo("PNG");
        assertThat(updated.getVersion()).isEqualTo("1.2.3");
        assertThat(updated.getLocked()).isTrue();
        assertThat(updated.getParent()).isEqualTo("mdi:ab-testing");
        assertThat(updated.getModificationCount()).isGreaterThan(icon.getModificationCount());
    }

    @Test
    void updateIcon_staleModificationCount_Test() {
        var refId = "updStaleTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        var update = new UpdateIconDTO();
        update.setModificationCount(icon.getModificationCount());
        update.setVersion("2.0");
        update(refId, icon.getId(), update).statusCode(NO_CONTENT.getStatusCode());

        // the same modification count is outdated now
        update.setVersion("3.0");
        update(refId, icon.getId(), update).statusCode(BAD_REQUEST.getStatusCode());
        assertThat(findIcon(refId, "mdi:abacus").getVersion()).isEqualTo("2.0");
    }

    @Test
    void updateIcon_onlyProvidedFields_Test() {
        var refId = "updFieldsTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        var update = new UpdateIconDTO();
        update.setPrefix("other");
        update(refId, icon.getId(), update).statusCode(NO_CONTENT.getStatusCode());

        var criteria = new IconCriteriaDTO();
        criteria.setPrefix("other");
        var result = search(refId, criteria);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).getName()).isEqualTo("mdi:abacus");
        assertThat(result.get(0).getLocked()).isFalse();
        // the icon left the iconset mdi
        assertThat(iconSets(refId).get(0).getIconCount()).isEqualTo(4);
    }

    @Test
    void updateIcon_prefix_updatesIconCounts_Test() {
        var refId = "updCountTheme";
        upload(refId);
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body("{\"prefix\":\"min\",\"icons\":{\"home\":{\"body\":\"<g/>\"}}}".getBytes())
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/upload")
                .then()
                .statusCode(CREATED.getStatusCode());
        assertThat(iconCounts(refId)).containsEntry("mdi", 5).containsEntry("min", 1);

        var update = new UpdateIconDTO();
        update.setPrefix("min");
        update(refId, findIcon(refId, "mdi:abacus").getId(), update).statusCode(NO_CONTENT.getStatusCode());

        assertThat(iconCounts(refId)).containsEntry("mdi", 4).containsEntry("min", 2);
    }

    @Test
    void updateIcon_notFound_Test() {
        var refId = "updNotFoundTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        update(refId, "unknown-id", new UpdateIconDTO()).statusCode(NOT_FOUND.getStatusCode());
        // the icon belongs to another refId
        update("otherRefId", icon.getId(), new UpdateIconDTO()).statusCode(NOT_FOUND.getStatusCode());
    }

    @Test
    void updateIcon_duplicate_Test() {
        var refId = "updDuplicateTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        var update = new UpdateIconDTO();
        update.setName("mdi:ab-testing");
        update(refId, icon.getId(), update).statusCode(BAD_REQUEST.getStatusCode());
    }

    @Test
    void searchByLocked_Test() {
        var refId = "lockSearchTheme";
        upload(refId);
        var update = new UpdateIconDTO();
        update.setLocked(true);
        update(refId, findIcon(refId, "mdi:abacus").getId(), update).statusCode(NO_CONTENT.getStatusCode());

        var lockedCriteria = new IconCriteriaDTO();
        lockedCriteria.setLocked(true);
        var unlockedCriteria = new IconCriteriaDTO();
        unlockedCriteria.setLocked(false);

        assertThat(search(refId, lockedCriteria)).extracting(IconDTO::getName).containsExactly("mdi:abacus");
        assertThat(search(refId, unlockedCriteria)).hasSize(4);
        assertThat(search(refId, new IconCriteriaDTO())).hasSize(5);
    }

    @Test
    void deleteIconSet_withLockedIcons_keepsIconSet_Test() {
        var refId = "lockDeleteTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");
        var update = new UpdateIconDTO();
        update.setLocked(true);
        update(refId, icon.getId(), update).statusCode(NO_CONTENT.getStatusCode());

        var response = deleteIconSet(refId).statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(DeleteIconSetResponseDTO.class);

        assertThat(response.getDeleted()).isFalse();
        assertThat(response.getErrorCode()).isEqualTo("ICONSET_CONTAINS_LOCKED_ICONS");
        assertThat(response.getResource().getPrefix()).isEqualTo("mdi");
        assertThat(response.getResource().getIconCount()).isEqualTo(1);
        assertThat(search(refId, new IconCriteriaDTO())).extracting(IconDTO::getName).containsExactly("mdi:abacus");
        // the iconset still exists with the number of the remaining icons
        assertThat(iconSets(refId)).hasSize(1);
        assertThat(iconSets(refId).get(0).getIconCount()).isEqualTo(1);

        // unlocked: the next deletion removes the icon and the iconset
        update.setLocked(false);
        update(refId, icon.getId(), update).statusCode(NO_CONTENT.getStatusCode());
        deleteIconSet(refId).statusCode(NO_CONTENT.getStatusCode());
        assertThat(search(refId, new IconCriteriaDTO())).isEmpty();
        assertThat(iconSets(refId)).isEmpty();
    }

    @Test
    void deleteIcon_Test() {
        var refId = "delIconTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        delete(refId, icon.getId()).statusCode(NO_CONTENT.getStatusCode());

        assertThat(search(refId, new IconCriteriaDTO())).extracting(IconDTO::getName).doesNotContain("mdi:abacus");
        assertThat(iconSets(refId).get(0).getIconCount()).isEqualTo(4);
        // deleted already
        delete(refId, icon.getId()).statusCode(NOT_FOUND.getStatusCode());
    }

    @Test
    void deleteIcon_locked_Test() {
        var refId = "delLockedIconTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");
        var update = new UpdateIconDTO();
        update.setLocked(true);
        update(refId, icon.getId(), update).statusCode(NO_CONTENT.getStatusCode());

        delete(refId, icon.getId()).statusCode(NO_CONTENT.getStatusCode());

        assertThat(search(refId, new IconCriteriaDTO())).extracting(IconDTO::getName).doesNotContain("mdi:abacus");
    }

    @Test
    void deleteIcon_notFound_Test() {
        var refId = "delNotFoundIconTheme";
        upload(refId);
        var icon = findIcon(refId, "mdi:abacus");

        delete(refId, "unknown-id").statusCode(NOT_FOUND.getStatusCode());
        // the icon belongs to another refId
        delete("otherRefId", icon.getId()).statusCode(NOT_FOUND.getStatusCode());
        assertThat(search(refId, new IconCriteriaDTO())).hasSize(5);
    }

    private void upload(String refId) {
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(FILE)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/upload")
                .then()
                .statusCode(CREATED.getStatusCode());
    }

    private io.restassured.response.ValidatableResponse update(String refId, String id, UpdateIconDTO update) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .pathParam("id", id)
                .when()
                .body(update)
                .contentType(APPLICATION_JSON)
                .put("/icons/{refId}/{id}")
                .then();
    }

    private io.restassured.response.ValidatableResponse deleteIconSet(String refId) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .pathParam("prefix", "mdi")
                .when()
                .delete("/iconsets/{refId}/{prefix}")
                .then();
    }

    private java.util.Map<String, Integer> iconCounts(String refId) {
        return iconSets(refId).stream()
                .collect(java.util.stream.Collectors.toMap(IconSetDTO::getPrefix, IconSetDTO::getIconCount));
    }

    private List<IconSetDTO> iconSets(String refId) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .get("/iconsets/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(GetIconSetsResponseDTO.class)
                .getIconSets();
    }

    private io.restassured.response.ValidatableResponse delete(String refId, String id) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .pathParam("id", id)
                .when()
                .delete("/icons/{refId}/{id}")
                .then();
    }

    private List<IconDTO> search(String refId, IconCriteriaDTO criteria) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(criteria)
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class)
                .getIcons();
    }

    private IconDTO findIcon(String refId, String name) {
        var criteria = new IconCriteriaDTO();
        criteria.getNames().add(name);
        var icons = search(refId, criteria);
        assertThat(icons).hasSize(1);
        return icons.get(0);
    }
}
