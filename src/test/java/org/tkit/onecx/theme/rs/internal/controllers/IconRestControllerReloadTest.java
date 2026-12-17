package org.tkit.onecx.theme.rs.internal.controllers;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static io.restassured.RestAssured.given;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static jakarta.ws.rs.core.Response.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.security.test.GenerateKeycloakClient;
import org.tkit.quarkus.test.WithDBData;

import com.github.tomakehurst.wiremock.WireMockServer;

import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconSetDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.UpdateIconDTO;
import gen.org.tkit.onecx.theme.rs.internal.model.ProblemDetailResponseDTO;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Reload of an iconset from its source url. Every test uses its own refId,
 * because the created icons are not removed
 * between the tests.
 */
@QuarkusTest
@TestHTTPEndpoint(IconRestController.class)
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write",
        "ocx-th:delete" })
class IconRestControllerReloadTest extends AbstractTest {

    private static WireMockServer wireMock;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(wireMockConfig().dynamicPort());
        wireMock.start();
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @Test
    void reloadIconSet_replacesIconsAndKeepsLockedOnes_Test() {
        var refId = "reloadTheme";
        stub("{\"prefix\":\"mdi\",\"info\":{\"name\":\"Old\",\"version\":\"1\"},"
                + "\"icons\":{\"abacus\":{\"body\":\"old\"},\"ab-testing\":{\"body\":\"old\"}}}");
        importIconSet(refId);
        var abacus = icon(refId, "mdi:abacus");
        var update = new UpdateIconDTO();
        update.setLocked(true);
        given().auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId).pathParam("id", abacus.getId())
                .when().body(update).contentType(APPLICATION_JSON)
                .put("/icons/{refId}/{id}")
                .then().statusCode(NO_CONTENT.getStatusCode());

        stub("{\"prefix\":\"mdi\",\"info\":{\"name\":\"New\",\"version\":\"2\"},"
                + "\"icons\":{\"abacus\":{\"body\":\"new\"},\"alpha\":{\"body\":\"new\"}}}");
        var iconSet = reload(refId).statusCode(OK.getStatusCode()).extract().as(IconSetDTO.class);

        assertThat(iconSet.getName()).isEqualTo("New");
        assertThat(iconSet.getVersion()).isEqualTo("2");
        assertThat(iconSet.getSourceUrl()).isEqualTo(url());
        assertThat(iconSet.getIconCount()).isEqualTo(2);
        var icons = icons(refId);
        assertThat(icons).extracting(IconDTO::getName).containsExactlyInAnyOrder("mdi:abacus", "mdi:alpha");
        // the locked icon is not replaced
        assertThat(icon(refId, "mdi:abacus").getBody()).isEqualTo("old");
        assertThat(icon(refId, "mdi:alpha").getBody()).isEqualTo("new");
    }

    @Test
    void reloadIconSet_sameVersionSameNames_keepsIcons_Test() {
        var refId = "reloadSameVersionTheme";
        stub("{\"prefix\":\"mdi\",\"info\":{\"name\":\"Same\",\"version\":\"1\"},"
                + "\"icons\":{\"abacus\":{\"body\":\"v1\"},\"ab-testing\":{\"body\":\"v1\"}}}");
        importIconSet(refId);
        var update = new UpdateIconDTO();
        update.setLocked(true);
        var abacus = icon(refId, "mdi:abacus");
        given().auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId).pathParam("id", abacus.getId())
                .when().body(update).contentType(APPLICATION_JSON)
                .put("/icons/{refId}/{id}")
                .then().statusCode(NO_CONTENT.getStatusCode());

        // the same version with the same non-locked names is downloaded again
        stub("{\"prefix\":\"mdi\",\"info\":{\"name\":\"Same\",\"version\":\"1\"},"
                + "\"icons\":{\"abacus\":{\"body\":\"v1\"},\"ab-testing\":{\"body\":\"v1\"}}}");
        var iconSet = reload(refId).statusCode(OK.getStatusCode()).extract().as(IconSetDTO.class);

        assertThat(iconSet.getVersion()).isEqualTo("1");
        // the icons of the unchanged version are kept, including the locked one
        var icons = icons(refId);
        assertThat(icons).extracting(IconDTO::getName).containsExactlyInAnyOrder("mdi:abacus", "mdi:ab-testing");
        assertThat(icon(refId, "mdi:abacus").getBody()).isEqualTo("v1");
    }

    @Test
    void reloadIconSet_sameVersionOtherNames_recreatesIcons_Test() {
        var refId = "reloadSameVersionRenamedTheme";
        stub("{\"prefix\":\"mdi\",\"info\":{\"name\":\"Same\",\"version\":\"1\"},"
                + "\"icons\":{\"abacus\":{\"body\":\"v1\"}}}");
        importIconSet(refId);

        // the same version but with another icon name
        stub("{\"prefix\":\"mdi\",\"info\":{\"name\":\"Same\",\"version\":\"1\"},"
                + "\"icons\":{\"alpha\":{\"body\":\"v1\"}}}");
        var iconSet = reload(refId).statusCode(OK.getStatusCode()).extract().as(IconSetDTO.class);

        assertThat(iconSet.getVersion()).isEqualTo("1");
        // the icons are recreated although the version did not change
        var icons = icons(refId);
        assertThat(icons).extracting(IconDTO::getName).containsExactly("mdi:alpha");
        assertThat(icon(refId, "mdi:alpha").getBody()).isEqualTo("v1");
    }

    @Test
    void reloadIconSet_withoutSourceUrl_Test() {
        var refId = "reloadNoSourceTheme";
        given().auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when().body("{\"prefix\":\"mdi\",\"icons\":{\"abacus\":{\"body\":\"x\"}}}".getBytes())
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/upload")
                .then().statusCode(CREATED.getStatusCode());

        var problem = reload(refId).statusCode(BAD_REQUEST.getStatusCode()).extract().as(ProblemDetailResponseDTO.class);

        assertThat(problem.getErrorCode()).isEqualTo("SOURCE_URL_MISSING");
        assertThat(icons(refId)).hasSize(1);
    }

    @Test
    void reloadIconSet_unknownRefId_Test() {
        reload("reloadUnknownTheme").statusCode(NOT_FOUND.getStatusCode());
    }

    @Test
    void reloadIconSet_downloadFails_keepsIcons_Test() {
        var refId = "reloadFailTheme";
        stub("{\"prefix\":\"mdi\",\"icons\":{\"abacus\":{\"body\":\"old\"}}}");
        importIconSet(refId);

        wireMock.resetAll();
        var problem = reload(refId).statusCode(BAD_REQUEST.getStatusCode()).extract().as(ProblemDetailResponseDTO.class);

        assertThat(problem.getErrorCode()).isEqualTo("ICONSET_DOWNLOAD_FAILED");
        assertThat(icons(refId)).extracting(IconDTO::getName).containsExactly("mdi:abacus");
    }

    @Test
    void reloadIconSet_otherPrefix_keepsIcons_Test() {
        var refId = "reloadPrefixTheme";
        stub("{\"prefix\":\"mdi\",\"icons\":{\"abacus\":{\"body\":\"old\"}}}");
        importIconSet(refId);

        stub("{\"prefix\":\"other\",\"icons\":{\"alpha\":{\"body\":\"new\"}}}");
        var problem = reload(refId).statusCode(BAD_REQUEST.getStatusCode()).extract().as(ProblemDetailResponseDTO.class);

        assertThat(problem.getErrorCode()).isEqualTo("ICONSET_PREFIX_MISMATCH");
        assertThat(icons(refId)).extracting(IconDTO::getName).containsExactly("mdi:abacus");
    }

    private static void stub(String body) {
        wireMock.resetAll();
        wireMock.stubFor(get(urlEqualTo("/iconset.json"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json").withBody(body)));
    }

    private static String url() {
        return "http://localhost:" + wireMock.port() + "/iconset.json";
    }

    private void importIconSet(String refId) {
        given().auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when().body(Map.of("url", url())).contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/import-url")
                .then().statusCode(OK.getStatusCode());
    }

    private io.restassured.response.ValidatableResponse reload(String refId) {
        return given().auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when().post("/iconsets/{refId}/reload")
                .then();
    }

    private IconDTO icon(String refId, String name) {
        return icons(refId).stream().filter(i -> name.equals(i.getName())).findFirst().orElseThrow();
    }

    private List<IconDTO> icons(String refId) {
        return given().auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when().body(new IconCriteriaDTO()).contentType(APPLICATION_JSON)
                .post("/icons/{refId}")
                .then().statusCode(OK.getStatusCode())
                .extract().as(IconListResponseDTO.class)
                .getIcons();
    }
}
