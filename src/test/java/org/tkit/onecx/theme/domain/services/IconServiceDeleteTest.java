package org.tkit.onecx.theme.domain.services;

import static io.restassured.RestAssured.given;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static jakarta.ws.rs.core.Response.Status.CREATED;
import static jakarta.ws.rs.core.Response.Status.NO_CONTENT;
import static jakarta.ws.rs.core.Response.Status.OK;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;
import org.tkit.onecx.theme.rs.internal.controllers.IconRestController;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.security.test.GenerateKeycloakClient;
import org.tkit.quarkus.test.WithDBData;

import gen.org.tkit.onecx.theme.rs.icon.internal.model.GetIconSetsResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Verifies that deleting an iconset also removes the icons that were created for it (symmetry with
 * createIcons which creates the icons together with the iconset).
 */
@QuarkusTest
@TestHTTPEndpoint(IconRestController.class)
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write", "ocx-th:delete" })
class IconServiceDeleteTest extends AbstractTest {

    private static final File FILE = new File(
            Objects.requireNonNull(IconServiceDeleteTest.class.getResource("/iconsets/mdi-test-iconset.json")).getFile());

    // fresh refId so the result is independent of other tests
    private static final String REF_ID = "delTheme";

    @Test
    void deleteIconSetRemovesItsIcons_Test() {
        // 1. upload the iconset => 3 icons + 2 aliases are created for REF_ID
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", REF_ID)
                .when()
                .body(FILE)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/upload")
                .then()
                .statusCode(CREATED.getStatusCode());

        var before = getIcons(REF_ID);
        assertThat(before).hasSize(5);

        // 2. delete the iconset
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", REF_ID)
                .pathParam("prefix", "mdi")
                .when()
                .delete("/iconsets/{refId}/{prefix}")
                .then()
                .statusCode(NO_CONTENT.getStatusCode());

        // 3. the iconset is gone
        var iconSets = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", REF_ID)
                .when()
                .get("/iconsets/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(GetIconSetsResponseDTO.class);
        assertThat(iconSets.getIconSets()).isEmpty();

        // 4. the icons created for the iconset must be removed as well
        var after = getIcons(REF_ID);
        assertThat(after).as("icons of the deleted iconset must be deleted too").isEmpty();
    }

    private List<gen.org.tkit.onecx.theme.rs.icon.internal.model.IconDTO> getIcons(String refId) {
        var iconCriteria = new IconCriteriaDTO();
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class)
                .getIcons();
    }
}
