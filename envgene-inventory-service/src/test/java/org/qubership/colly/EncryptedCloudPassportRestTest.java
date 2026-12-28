package org.qubership.colly;

import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

/**
 * Loads the encrypted repository of {@code tests/integration} with the real sops binary and reads it through the REST API.
 */
@QuarkusTest
@WithTestResource(SopsTestResource.class)
@TestProfile(EncryptedCloudPassportRestTest.WithAgeKey.class)
class EncryptedCloudPassportRestTest {

    private static final String FIXTURES = "../tests/integration/fixtures/inventory-service/";

    public static class WithAgeKey implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            // Generated only for the tests, the same key as in tests/integration
            return Map.of(SopsService.AGE_KEYS_PROPERTY, "AGE-SECRET-KEY-1CLHWD90XWV3L23WDYVJ5TSC3HU3MEAFJ5W75YTEHMHRAEP8LH2VSYZVP3J"); // gitleaks:allow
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
    void sync_loadsDecryptedToken_andEmptyTokenOfBrokenCreds() {
        mockGitService.setCloneAction((url, dest) -> FileUtils.copyDirectory(
                new File(FIXTURES + (url.equals("gitrepo_project") ? "project" : FilenameUtils.getBaseName(url))), dest));

        given()
                .when().post("/colly/v2/inventory-service/manual-sync")
                .then()
                .statusCode(204);

        given()
                .when().get("/colly/v2/inventory-service/internal/cluster-infos")
                .then()
                .statusCode(200)
                .body("find { it.name == 'encrypted-cluster' }.token", equalTo("some_token_for_test_cluster"))
                .body("find { it.name == 'broken-creds-cluster' }.token", equalTo(""))
                .body("find { it.name == 'broken-creds-cluster' }.environments.name", equalTo(List.of("env-broken")));
    }
}
