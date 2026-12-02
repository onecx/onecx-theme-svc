package org.tkit.onecx.theme.rs.internal.controllers;

import static io.restassured.RestAssured.given;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static jakarta.ws.rs.core.Response.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.security.test.GenerateKeycloakClient;
import org.tkit.quarkus.test.WithDBData;

import gen.org.tkit.onecx.theme.rs.icon.internal.model.GetIconSetsResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconSetDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.UpdateIconDTO;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Upload of an iconset: creates or refreshes the iconset and creates the icons which do not exist yet. Every test uses its
 * own refId, because the created icons are not removed between the tests.
 */
@QuarkusTest
@TestHTTPEndpoint(IconRestController.class)
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write", "ocx-th:delete" })
class IconRestControllerUploadTest extends AbstractTest {

    private static final File FILE = new File(
            Objects.requireNonNull(IconRestControllerUploadTest.class.getResource("/iconsets/mdi-test-iconset.json"))
                    .getFile());

    // same prefix as the file, other info and one additional icon, ab-testing exists already
    private static final String CHANGED = """
            {"prefix":"mdi","info":{"name":"Changed","version":"9.9.9","total":4},
             "icons":{"home":{"body":"<g/>"},"ab-testing":{"body":"<changed/>"}}}""";

    @Test
    void uploadSameIconSetTwice_Test() {
        var refId = "uploadTwiceTheme";
        upload(refId, file());
        upload(refId, file());

        assertThat(iconSets(refId)).hasSize(1);
        assertThat(icons(refId)).hasSize(5);
    }

    @Test
    void uploadRefreshesIconSetAndCreatesMissingIcons_Test() {
        var refId = "uploadRefreshTheme";
        upload(refId, file());
        upload(refId, CHANGED.getBytes(StandardCharsets.UTF_8));

        var iconSets = iconSets(refId);
        assertThat(iconSets).hasSize(1);
        assertThat(iconSets.get(0).getName()).isEqualTo("Changed");
        assertThat(iconSets.get(0).getVersion()).isEqualTo("9.9.9");
        assertThat(iconSets.get(0).getIconCount()).isEqualTo(4);

        var icons = icons(refId);
        // 5 existing icons + home
        assertThat(icons).hasSize(6);
        var home = find(icons, "mdi:home");
        assertThat(home.getVersion()).isEqualTo("9.9.9");
        // existing icons are not changed
        var existing = find(icons, "mdi:ab-testing");
        assertThat(existing.getBody()).isNotEqualTo("<changed/>");
        assertThat(existing.getVersion()).isEqualTo("7.4.47");
    }

    @Test
    void uploadWithExistingLockedIcon_Test() {
        var refId = "uploadLockedTheme";
        upload(refId, file());
        var update = new UpdateIconDTO();
        update.setLocked(true);
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .pathParam("id", find(icons(refId), "mdi:abacus").getId())
                .when()
                .body(update)
                .contentType(APPLICATION_JSON)
                .put("/icons/{refId}/{id}")
                .then()
                .statusCode(NO_CONTENT.getStatusCode());
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .pathParam("prefix", "mdi")
                .when()
                .delete("/iconsets/{refId}/{prefix}")
                .then()
                .statusCode(NO_CONTENT.getStatusCode());
        assertThat(iconSets(refId)).isEmpty();
        assertThat(icons(refId)).hasSize(1);

        // the locked icon exists already: the iconset and the other icons are created
        upload(refId, file());

        assertThat(iconSets(refId)).hasSize(1);
        var icons = icons(refId);
        assertThat(icons).hasSize(5);
        assertThat(find(icons, "mdi:abacus").getLocked()).isTrue();
    }

    private void upload(String refId, byte[] body) {
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(body)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}")
                .then()
                .statusCode(CREATED.getStatusCode());
    }

    private static byte[] file() {
        try {
            return Files.readAllBytes(FILE.toPath());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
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

    private List<IconDTO> icons(String refId) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(new IconCriteriaDTO())
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class)
                .getIcons();
    }

    private static IconDTO find(List<IconDTO> icons, String name) {
        return icons.stream().filter(i -> name.equals(i.getName())).findFirst().orElseThrow();
    }
}
