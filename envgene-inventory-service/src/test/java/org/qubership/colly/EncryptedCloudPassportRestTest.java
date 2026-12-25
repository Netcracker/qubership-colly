package org.qubership.colly;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import org.apache.commons.io.FileUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

/**
 * An encrypted Cloud Passport on its whole way from the repository to the REST API, with the real sops binary.
 * The case without a key is in {@code InventoryServiceRestTest}.
 */
@QuarkusTest
@TestProfile(EncryptedCloudPassportRestTest.WithAgeKey.class)
class EncryptedCloudPassportRestTest {

    public static class WithAgeKey implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(SopsService.AGE_KEYS_PROPERTY, SopsServiceTest.CLASSIC);
        }
    }

    @Inject
    MockGitService mockGitService;

    @AfterEach
    void tearDown() {
        mockGitService.reset();
    }

    @Test
    @TestSecurity(user = "test")
    void sync_loadsClusterWithDecryptedToken() {
        SopsServiceTest.assumeSopsAvailable();
        mockGitService.setCloneAction((url, dest) -> {
            FileUtils.copyDirectory(new File("src/test/resources/" + url), dest);
            File creds = new File(dest, "environments/test-cluster/cloud-passport/test-cluster-creds.yml");
            if (creds.exists()) {
                FileUtils.copyFile(new File("src/test/resources/sops/encrypted-creds.yml"), creds);
            }
        });

        given()
                .when().post("/colly/v2/inventory-service/manual-sync")
                .then()
                .statusCode(204);

        given()
                .when().get("/colly/v2/inventory-service/internal/cluster-infos")
                .then()
                .statusCode(200)
                .rootPath("find { it.name == 'test-cluster' }")
                .body("token", equalTo("some_token_for_test_cluster"))
                .body("monitoringUrl", equalTo("http://localhost:8428"))
                .body("environments.name", hasItem("env-test"));
    }
}
