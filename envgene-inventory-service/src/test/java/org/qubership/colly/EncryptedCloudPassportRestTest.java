package org.qubership.colly;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

/**
 * Loads {@code gitrepo_with_encrypted_cloudpassports} with the real sops binary. Both clusters are encrypted for
 * the configured key, but the encrypted token of {@code broken-token-cluster} is damaged.
 */
@QuarkusTest
@WithTestResource(SopsTestResource.class)
@TestProfile(EncryptedCloudPassportRestTest.EncryptedRepository.class)
@TestSecurity(user = "test")
class EncryptedCloudPassportRestTest {

    public static class EncryptedRepository implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "colly.eis.project.repo.url", "gitrepo_project_encrypted",
                    SopsService.AGE_KEYS_PROPERTY, SopsServiceTest.CLASSIC);
        }
    }

    @BeforeEach
    void setUp() {
        given()
                .when().post("/colly/v2/inventory-service/manual-sync")
                .then()
                .statusCode(204);
    }

    @Test
    void encryptedToken_isDecrypted() {
        given()
                .when().get("/colly/v2/inventory-service/internal/cluster-infos")
                .then()
                .statusCode(200)
                .rootPath("find { it.name == 'encrypted-cluster' }")
                .body("token", equalTo("some_token_for_test_cluster"))
                .body("cloudApiHost", equalTo("https://encrypted-cluster.example.com:443"))
                .body("environments.name", contains("env-1"));
    }

    @Test
    void brokenToken_isEmpty_andTheRestIsLoaded() {
        given()
                .when().get("/colly/v2/inventory-service/internal/cluster-infos")
                .then()
                .statusCode(200)
                .rootPath("find { it.name == 'broken-token-cluster' }")
                .body("token", equalTo(""))
                .body("cloudApiHost", equalTo("https://broken-token-cluster.example.com:443"))
                .body("environments.name", contains("env-1"));
    }
}
