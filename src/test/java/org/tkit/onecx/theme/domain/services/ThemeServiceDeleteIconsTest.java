package org.tkit.onecx.theme.domain.services;

import static io.restassured.RestAssured.given;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static jakarta.ws.rs.core.Response.Status.CREATED;
import static jakarta.ws.rs.core.Response.Status.NO_CONTENT;
import static jakarta.ws.rs.core.Response.Status.OK;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.security.test.GenerateKeycloakClient;
import org.tkit.quarkus.test.WithDBData;

import gen.org.tkit.onecx.theme.rs.icon.internal.model.GetIconSetsResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import io.quarkus.test.junit.QuarkusTest;

/** Iconsets and icons reference the theme only by name (refId), so deleting the theme must delete them explicitly. */
@QuarkusTest
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write", "ocx-th:delete" })
class ThemeServiceDeleteIconsTest extends AbstractTest {

    private static final File FILE = new File(
            Objects.requireNonNull(ThemeServiceDeleteIconsTest.class.getResource("/iconsets/mdi-test-iconset.json"))
                    .getFile());

    // name of the theme DELETE_1 in the test data
    private static final String THEME_ID = "DELETE_1";
    private static final String REF_ID = "toDelete";
    private static final String OTHER_REF_ID = "cg";

    @Test
    void deleteTheme_deletesIconSetsAndIconsOfTheTheme_Test() {
        uploadIconSet(REF_ID);
        uploadIconSet(OTHER_REF_ID);
        assertThat(iconSets(REF_ID).getIconSets()).hasSize(1);
        assertThat(icons(REF_ID).getIcons()).hasSize(5);

        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("id", THEME_ID)
                .when()
                .delete("/internal/themes/{id}")
                .then()
                .statusCode(NO_CONTENT.getStatusCode());

        assertThat(iconSets(REF_ID).getIconSets()).isEmpty();
        assertThat(icons(REF_ID).getIcons()).isEmpty();

        // other themes are not affected
        assertThat(iconSets(OTHER_REF_ID).getIconSets()).hasSize(1);
        assertThat(icons(OTHER_REF_ID).getIcons()).hasSize(5);
    }

    private void uploadIconSet(String refId) {
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(FILE)
                .contentType(APPLICATION_JSON)
                .post("/internal/iconsets/{refId}/upload")
                .then()
                .statusCode(CREATED.getStatusCode());
    }

    private GetIconSetsResponseDTO iconSets(String refId) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .get("/internal/iconsets/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(GetIconSetsResponseDTO.class);
    }

    private IconListResponseDTO icons(String refId) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(new IconCriteriaDTO())
                .contentType(APPLICATION_JSON)
                .post("/internal/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class);
    }
}
