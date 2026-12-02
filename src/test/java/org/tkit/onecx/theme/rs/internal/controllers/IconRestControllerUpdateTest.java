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

import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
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
    void deleteIconSet_keepsLockedIcons_Test() {
        var refId = "lockDeleteTheme";
        upload(refId);
        var update = new UpdateIconDTO();
        update.setLocked(true);
        update(refId, findIcon(refId, "mdi:abacus").getId(), update).statusCode(NO_CONTENT.getStatusCode());

        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .pathParam("prefix", "mdi")
                .when()
                .delete("/iconsets/{refId}/{prefix}")
                .then()
                .statusCode(NO_CONTENT.getStatusCode());

        assertThat(search(refId, new IconCriteriaDTO())).extracting(IconDTO::getName).containsExactly("mdi:abacus");
    }

    private void upload(String refId) {
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(FILE)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}")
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
