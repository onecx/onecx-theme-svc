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
import java.util.Map;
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
import gen.org.tkit.onecx.theme.rs.internal.model.ProblemDetailResponseDTO;
import io.quarkus.test.common.http.TestHTTPEndpoint;
import io.quarkus.test.junit.QuarkusTest;

/**
 * Upload of an iconset: creates or refreshes the iconset and creates the icons
 * which do not exist yet. Every test uses its
 * own refId, because the created icons are not removed between the tests.
 */
@QuarkusTest
@TestHTTPEndpoint(IconRestController.class)
@WithDBData(value = "data/testdata-internal.xml", deleteBeforeInsert = true, rinseAndRepeat = true)
@GenerateKeycloakClient(clientName = "testClient", scopes = { "ocx-th:all", "ocx-th:read", "ocx-th:write",
        "ocx-th:delete" })
class IconRestControllerUploadTest extends AbstractTest {

    private static final File FILE = new File(
            Objects.requireNonNull(IconRestControllerUploadTest.class.getResource("/iconsets/mdi-test-iconset.json"))
                    .getFile());

    // same prefix as the file, other info and one additional icon, ab-testing
    // exists already
    private static final String CHANGED = """
            {"prefix":"mdi","width":448,"height":512,"info":{"name":"Changed","version":"9.9.9","total":4},
             "icons":{"home":{"body":"<g/>"},"ab-testing":{"body":"<changed/>"}}}""";

    // the iconset has a size, one icon and one alias have an own one
    private static final String WITH_SIZE = """
            {"prefix":"dim","width":24,"height":24,"info":{"name":"Dim","version":"1"},
             "icons":{"a":{"body":"<g/>"},"b":{"body":"<g/>","width":16}},
             "aliases":{"c":{"parent":"b","height":10}}}""";

    @Test
    void uploadTakesSizeFromIconOrIconSet_Test() {
        var refId = "uploadSizeTheme";
        upload(refId, WITH_SIZE.getBytes(StandardCharsets.UTF_8));

        var icons = icons(refId);
        assertThat(icons).hasSize(3);
        var a = find(icons, "dim:a");
        assertThat(a.getWidth()).isEqualByComparingTo("24");
        assertThat(a.getHeight()).isEqualByComparingTo("24");
        var b = find(icons, "dim:b");
        assertThat(b.getWidth()).isEqualByComparingTo("16");
        assertThat(b.getHeight()).isEqualByComparingTo("24");
        var c = find(icons, "dim:c");
        assertThat(c.getWidth()).isEqualByComparingTo("24");
        assertThat(c.getHeight()).isEqualByComparingTo("10");
    }

    @Test
    void uploadWithoutSize_Test() {
        var refId = "uploadNoSizeTheme";
        upload(refId, file());

        assertThat(icons(refId)).allSatisfy(icon -> {
            assertThat(icon.getWidth()).isNull();
            assertThat(icon.getHeight()).isNull();
        });
    }

    @Test
    void uploadSameIconSetTwice_Test() {
        var refId = "uploadTwiceTheme";
        upload(refId, file());
        upload(refId, file());

        assertThat(iconSets(refId)).hasSize(1);
        // the count is the number of icons (3 icons + 2 aliases), not the total of the
        // uploaded data
        assertThat(iconSets(refId).get(0).getIconCount()).isEqualTo(5);
        // the file contains no width and height
        assertThat(iconSets(refId).get(0).getWidth()).isNull();
        assertThat(iconSets(refId).get(0).getHeight()).isNull();
        assertThat(icons(refId)).hasSize(5);
    }

    @Test
    void uploadStoresInfoOfIconSet_Test() {
        var refId = "uploadInfoTheme";
        upload(refId, file());

        var info = asMap(iconSets(refId).get(0).getInfo());
        assertThat(info).containsEntry("name", "Material Design Icons").containsEntry("version", "7.4.47");
        assertThat(asMap(info.get("author"))).containsEntry("name", "Pictogrammers");
    }

    @Test
    void uploadWithoutInfo_Test() {
        var refId = "uploadNoInfoTheme";
        upload(refId, "{\"prefix\":\"noinfo\",\"icons\":{\"a\":{\"body\":\"<g/>\"}}}".getBytes(StandardCharsets.UTF_8));

        assertThat(iconSets(refId).get(0).getInfo()).isNull();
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
        // the info is replaced by the one of the uploaded data
        assertThat(asMap(iconSets.get(0).getInfo())).containsEntry("name", "Changed").containsEntry("total", 4)
                .doesNotContainKey("author");
        // width and height are taken from the top level of the uploaded data
        assertThat(iconSets.get(0).getWidth()).isEqualByComparingTo("448");
        assertThat(iconSets.get(0).getHeight()).isEqualByComparingTo("512");
        // 5 existing icons + home
        assertThat(iconSets.get(0).getIconCount()).isEqualTo(6);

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
                .statusCode(OK.getStatusCode());
        // the locked icon is kept, so is the iconset with the number of the remaining
        // icons
        assertThat(iconSets(refId)).hasSize(1);
        assertThat(iconSets(refId).get(0).getIconCount()).isEqualTo(1);
        assertThat(icons(refId)).hasSize(1);

        // the locked icon exists already: the iconset is refreshed and the other icons
        // are created
        upload(refId, file());

        assertThat(iconSets(refId)).hasSize(1);
        assertThat(iconSets(refId).get(0).getIconCount()).isEqualTo(5);
        var icons = icons(refId);
        assertThat(icons).hasSize(5);
        assertThat(find(icons, "mdi:abacus").getLocked()).isTrue();
    }

    @Test
    void uploadIconSetWithoutPrefix_Test() {
        var refId = "uploadNoPrefixTheme";
        var iconSet = "{\"info\":{\"name\":\"No Prefix\",\"version\":\"1\"},\"icons\":{\"home\":{\"body\":\"<g/>\"}}}";

        var problem = given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body(iconSet)
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}")
                .then()
                .statusCode(BAD_REQUEST.getStatusCode())
                .contentType(APPLICATION_JSON)
                .extract().as(ProblemDetailResponseDTO.class);
        assertThat(problem.getErrorCode()).isEqualTo("ICONSET_MISSING_PREFIX");
        // nothing was created
        assertThat(iconSets(refId)).isEmpty();
        // a prefix which is not a string is rejected as well
        given()
                .auth().oauth2(getKeycloakClientToken("testClient"))
                .pathParam("refId", refId)
                .when()
                .body("{\"prefix\":123,\"icons\":{\"home\":{\"body\":\"<g/>\"}}}")
                .contentType(APPLICATION_JSON)
                .post("/iconsets/{refId}")
                .then()
                .statusCode(BAD_REQUEST.getStatusCode());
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value) {
        return (Map<String, Object>) value;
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
