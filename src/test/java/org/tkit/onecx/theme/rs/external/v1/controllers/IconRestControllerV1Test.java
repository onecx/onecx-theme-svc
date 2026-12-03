package org.tkit.onecx.theme.rs.external.v1.controllers;

import static io.restassured.RestAssured.given;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static jakarta.ws.rs.core.Response.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.security.test.GenerateKeycloakClient;
import org.tkit.quarkus.test.WithDBData;

import gen.org.tkit.onecx.theme.rs.icon.v1.model.IconCriteriaDTOV1;
import gen.org.tkit.onecx.theme.rs.icon.v1.model.IconListResponseDTOV1;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@TestHTTPEndpoint(IconRestControllerV1.class)
@WithDBData(value = "data/testdata-external.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:read" })
class IconRestControllerV1Test extends AbstractTest {

    @Test
    void retrieveIcons_Test() {

        var iconCriteria = new IconCriteriaDTOV1();
        iconCriteria.getNames().add("prime:icon1");
        iconCriteria.getNames().add("prime:icon2");
        iconCriteria.getNames().add("prime:icon3");
        iconCriteria.getNames().add("prime:icon4");

        var output = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "cg")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post()
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTOV1.class);

        assertThat(output).isNotNull();
        assertThat(output.getIcons().size()).isEqualTo(3);
    }

    @Test
    void retrieveIcons_byPrefix_Test() {

        var iconCriteria = new IconCriteriaDTOV1();
        iconCriteria.setPrefix("prime");
        iconCriteria.getNames().add("prime:icon1");
        iconCriteria.getNames().add("prime:icon2");

        var output = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "cg")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post()
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTOV1.class);

        assertThat(output.getIcons()).hasSize(2);
        assertThat(output.getIcons()).allSatisfy(icon -> {
            assertThat(icon.getPrefix()).isEqualTo("prime");
            assertThat(icon.getLocked()).isFalse();
        });
    }

    @Test
    void retrieveIcons_unknownPrefix_Test() {

        var iconCriteria = new IconCriteriaDTOV1();
        iconCriteria.setPrefix("unknown");
        iconCriteria.getNames().add("prime:icon1");

        var output = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "cg")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post()
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTOV1.class);

        assertThat(output.getIcons()).isEmpty();
    }

    @Test
    void retrieveIcons_size_Test() {

        var iconCriteria = new IconCriteriaDTOV1();
        iconCriteria.getNames().add("prime:icon1");
        iconCriteria.getNames().add("prime:icon2");

        var icons = search(iconCriteria).getIcons();

        var icon1 = icons.stream().filter(i -> "prime:icon1".equals(i.getName())).findFirst().orElseThrow();
        assertThat(icon1.getWidth()).isEqualByComparingTo("16");
        assertThat(icon1.getHeight()).isEqualByComparingTo("24");
        // no size available
        var icon2 = icons.stream().filter(i -> "prime:icon2".equals(i.getName())).findFirst().orElseThrow();
        assertThat(icon2.getWidth()).isNull();
        assertThat(icon2.getHeight()).isNull();
    }

    @Test
    void retrieveIcons_byLocked_Test() {

        var unlocked = new IconCriteriaDTOV1();
        unlocked.setLocked(false);
        unlocked.getNames().add("prime:icon1");
        unlocked.getNames().add("prime:icon2");

        var locked = new IconCriteriaDTOV1();
        locked.setLocked(true);
        locked.getNames().add("prime:icon1");
        locked.getNames().add("prime:icon2");

        assertThat(search(unlocked).getIcons()).hasSize(2);
        assertThat(search(locked).getIcons()).isEmpty();
    }

    private IconListResponseDTOV1 search(IconCriteriaDTOV1 iconCriteria) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "cg")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post()
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconListResponseDTOV1.class);
    }

    @Test
    void retrieveIcons_missing_criteria_Test() {

        var iconCriteria = new IconCriteriaDTOV1();
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", "themeName")
                .when()
                .body(iconCriteria)
                .contentType(APPLICATION_JSON)
                .post()
                .then()
                .statusCode(BAD_REQUEST.getStatusCode());
    }
}
