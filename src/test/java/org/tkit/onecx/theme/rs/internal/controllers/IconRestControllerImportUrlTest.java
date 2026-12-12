package org.tkit.onecx.theme.rs.internal.controllers;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static io.restassured.RestAssured.given;
import static jakarta.ws.rs.core.MediaType.APPLICATION_JSON;
import static jakarta.ws.rs.core.Response.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.ws.rs.core.Response.Status;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.tkit.onecx.theme.test.AbstractTest;
import org.tkit.quarkus.security.test.GenerateKeycloakClient;
import org.tkit.quarkus.test.WithDBData;

import com.github.tomakehurst.wiremock.WireMockServer;

import gen.org.tkit.onecx.theme.rs.icon.internal.model.GetIconSetsResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconCriteriaDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconListResponseDTO;
import gen.org.tkit.onecx.theme.rs.icon.internal.model.IconSetDTO;
import gen.org.tkit.onecx.theme.rs.internal.model.ProblemDetailResponseDTO;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Import of an iconset from a url: imports it like an upload does and remembers the source url and the import date. The
 * import of a refId which already has an iconset from a url fails. Every test uses its own refId, because the created
 * icons are not removed between the tests.
 */
@QuarkusTest
@TestHTTPEndpoint(IconRestController.class)
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write", "ocx-th:delete" })
class IconRestControllerImportUrlTest extends AbstractTest {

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
    void importIconSetFromUrl_Test() {
        var refId = "importUrlTheme";
        var url = url("/iconset.json");
        stubIconSet();

        var iconSet = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(Map.of("url", url))
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/import-url")
                .then()
                .statusCode(OK.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(IconSetDTO.class);

        assertThat(iconSet.getRefId()).isEqualTo(refId);
        assertThat(iconSet.getPrefix()).isEqualTo("mdi");
        assertThat(iconSet.getSourceUrl()).isEqualTo(url);
        assertThat(iconSet.getImportDate()).isNotNull();
        // the "info" part of the downloaded data is stored and returned as JSON
        assertThat(asMap(iconSet.getInfo())).containsEntry("name", "Material Design Icons");

        // the icons of the iconset are imported as well
        assertThat(icons(refId)).isNotEmpty();

        // the iconset is returned by the query as well
        assertThat(iconSets(refId)).singleElement().satisfies(set -> {
            assertThat(set.getSourceUrl()).isEqualTo(url);
            assertThat(set.getImportDate()).isNotNull();
        });
    }

    @Test
    void importIconSetTwiceFails_Test() {
        var refId = "importUrlTwiceTheme";
        var url = url("/iconset.json");
        stubIconSet();

        // the first import sets the source url
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(Map.of("url", url))
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/import-url")
                .then()
                .statusCode(OK.getStatusCode());

        // a second import is rejected
        var problem = importIconSet(refId, url, BAD_REQUEST);
        assertThat(problem.getErrorCode()).isEqualTo("SOURCE_URL_ALREADY_SET");
        assertThat(iconSets(refId)).hasSize(1);
    }

    @Test
    void importIconSetFromUnknownUrl_Test() {
        var refId = "importUrlUnknownTheme";
        // no stub registered, the download fails with the 404 of the wire mock
        var problem = importIconSet(refId, url("/missing.json"), BAD_REQUEST);
        assertThat(problem.getErrorCode()).isEqualTo("ICONSET_DOWNLOAD_FAILED");
        assertThat(iconSets(refId)).isEmpty();
    }

    @Test
    void importIconSetWithoutPrefix_Test() {
        var refId = "importUrlNoPrefixTheme";
        var url = url("/iconset-noprefix.json");
        wireMock.stubFor(get(urlEqualTo("/iconset-noprefix.json"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody("{\"info\":{\"name\":\"No Prefix\"},\"icons\":{}}")));

        var problem = importIconSet(refId, url, BAD_REQUEST);
        assertThat(problem.getErrorCode()).isEqualTo("ICONSET_MISSING_PREFIX");
        assertThat(iconSets(refId)).isEmpty();
    }

    private void stubIconSet() {
        wireMock.resetAll();
        wireMock.stubFor(get(urlEqualTo("/iconset.json"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "application/json")
                        .withBody(fixture("mdi-test-iconset.json"))));
    }

    private ProblemDetailResponseDTO importIconSet(String refId, String url, Status status) {
        return given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(Map.of("url", url))
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}/import-url")
                .then()
                .statusCode(status.getStatusCode())
                .extract().as(ProblemDetailResponseDTO.class);
    }

    private static String url(String path) {
        return "http://localhost:" + wireMock.port() + path;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static String fixture(String name) {
        try (InputStream in = Objects
                .requireNonNull(IconRestControllerImportUrlTest.class.getResourceAsStream("/iconsets/" + name))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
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
}
