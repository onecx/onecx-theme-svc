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

import gen.org.tkit.onecx.theme.rs.icon.internal.model.GetIconSetsResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@TestHTTPEndpoint(IconRestController.class)
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write", "ocx-th:delete" })
class IconRestControllerTest extends AbstractTest {

    private static final File FILE = new File(
            Objects.requireNonNull(ImageRestControllerTest.class.getResource("/iconsets/mdi-test-iconset.json")).getFile());

    @Test
    void uploadIconSetAndRetrieveIcons_Test() {

        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .body(FILE)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}")
                .then()
                .statusCode(CREATED.getStatusCode());

        //repeated upload => refreshes the iconset, no icon is duplicated
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .body(FILE)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}")
                .then()
                .statusCode(CREATED.getStatusCode());

        var iconCriteria = new IconCriteriaDTO();
        iconCriteria.getNames().add("mdi:ab-testing");
        iconCriteria.getNames().add("mdi:abacus");
        iconCriteria.getNames().add("mdi:car-tyre-warning");
        iconCriteria.setPrefix("mdi");
        var output = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class);

        assertThat(output).isNotNull();
        assertThat(output.getIcons().size()).isEqualTo(3);
        // prefix, version and locked are taken over from the iconset
        assertThat(output.getIcons()).allSatisfy(icon -> {
            assertThat(icon.getPrefix()).isEqualTo("mdi");
            assertThat(icon.getVersion()).isEqualTo("7.4.47");
            assertThat(icon.getLocked()).isFalse();
        });

        //constraint exception, missing criteria
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(BAD_REQUEST.getStatusCode());
    }

    @Test
    void retrieveIconsWithUnknownPrefix_Test() {

        var iconCriteria = new IconCriteriaDTO();
        iconCriteria.setPrefix("unknown");

        var output = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class);

        assertThat(output.getIcons()).isEmpty();
    }

    @Test
    void retrieveIconsWithEmptyCriteria_Test() {

        var iconCriteria = new IconCriteriaDTO();

        var output = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class);

        assertThat(output).isNotNull();
        assertThat(output.getIcons().size()).isEqualTo(5);

        iconCriteria.setNames(List.of());
        var outputEmptyList = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTO.class);

        assertThat(outputEmptyList).isNotNull();
        assertThat(outputEmptyList.getIcons().size()).isEqualTo(5);
    }

    @Test
    void uploadIconSetWithoutAliasesAndInfo_Test() {
        var iconSet = "{\"prefix\":\"min\",\"icons\":{\"home\":{\"body\":\"<path d=\\\"M0 0\\\"/>\"}}}";

        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "minimalTheme")
                .when()
                .body(iconSet)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}")
                .then()
                .statusCode(CREATED.getStatusCode());
    }

    @Test
    void getIconSetsAndDeleteIconSet_Test() {

        var res = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .get("/iconsets/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(GetIconSetsResponseDTO.class);

        assertThat(res).isNotNull();
        assertThat(1).isEqualTo(res.getIconSets().size());

        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .pathParam("prefix", "mdi")
                .when()
                .delete("/iconsets/{refId}/{prefix}")
                .then()
                .statusCode(NO_CONTENT.getStatusCode());

        //check if deleted
        var deleteRes = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .get("/iconsets/{refId}")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(GetIconSetsResponseDTO.class);

        assertThat(deleteRes.getIconSets().isEmpty());
    }
}
