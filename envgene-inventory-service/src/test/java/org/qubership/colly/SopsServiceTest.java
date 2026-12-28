package org.qubership.colly;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs the real sops binary; outside CI the tests that need it are skipped when it is not on PATH,
 * in CI they fail because the workflow has to install sops. The keys were generated for this test only,
 * the file is encrypted for CLASSIC and POST_QUANTUM and is shared with the functional container tests.
 */
class SopsServiceTest {

    static final String CLASSIC = "AGE-SECRET-KEY-1CLHWD90XWV3L23WDYVJ5TSC3HU3MEAFJ5W75YTEHMHRAEP8LH2VSYZVP3J"; // gitleaks:allow
    private static final String POST_QUANTUM = "AGE-SECRET-KEY-PQ-1JAUL2XLZRXFE4WSSNSNSPCQGPHEMFSU2DTGAK6NKN7Q73WFSZX8QCV3JJG"; // gitleaks:allow
    private static final String NOT_A_RECIPIENT = "AGE-SECRET-KEY-1KY72ZVJ4RC0KT3XYQWRLLC0T5F7Z0SMWNNNFVP3AQ8VGW4CSF6KQGV0VUJ"; // gitleaks:allow
    private static final String TOKEN = "some_token_for_test_cluster";
    private static final Path ENCRYPTED_CREDS = Path.of("..", "tests", "functional", "fixtures", "encrypted-instance",
            "environments", "encrypted-cluster", "cloud-passport", "encrypted-cluster-creds.yml");

    private final ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
    private byte[] encrypted;

    @BeforeEach
    void setUp() throws IOException {
        encrypted = Files.readAllBytes(ENCRYPTED_CREDS);
    }

    @Test
    void isEncrypted_byTopLevelSopsKey() throws IOException {
        SopsService service = service(null);

        assertTrue(service.isEncrypted(encrypted));
        assertFalse(service.isEncrypted("token:\n  data:\n    sops: value\n".getBytes(StandardCharsets.UTF_8)));
        assertFalse(service.isEncrypted(new byte[0]));
    }

    @Test
    void decrypt_withAnyRecipientKey() throws IOException {
        assumeSopsAvailable();
        for (String key : new String[]{CLASSIC, POST_QUANTUM}) {
            assertDecrypted(service(key));
        }
    }

    @Test
    void decrypt_withSeveralKeys_usesTheMatchingOne() throws IOException {
        assumeSopsAvailable();

        assertDecrypted(service(NOT_A_RECIPIENT + "\n" + CLASSIC));
        assertDecrypted(service("# created: 2026-01-01\n" + CLASSIC + "\n\n" + NOT_A_RECIPIENT + "\n"));
    }

    @Test
    void decrypt_withoutKey_namesTheProperty() {
        for (String keys : new String[]{null, "", " \n"}) {
            SopsService service = service(keys);
            SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));
            assertThat(e.getMessage(), containsString("colly.eis.sops.age-keys"));
        }
    }

    @Test
    void decrypt_withWrongKey_failsWithShortMessageWithoutKey() {
        assumeSopsAvailable();
        SopsService service = service(NOT_A_RECIPIENT);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));

        assertThat(e.getMessage(), containsString("did not match any of the recipients"));
        assertThat(e.getMessage(), not(containsString("AGE-SECRET-KEY")));
        assertThat(e.getMessage().length(), lessThan(2000));
    }

    @Test
    void decrypt_malformedKey_isNotPrinted() {
        assumeSopsAvailable();
        String malformed = CLASSIC.substring(0, CLASSIC.length() - 1) + "!";
        SopsService service = service(malformed);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));

        assertThat(e.getMessage(), containsString("failed to parse"));
        assertThat(e.getMessage(), not(containsString(malformed)));
    }

    @Test
    void decrypt_changedFile_fails() {
        assumeSopsAvailable();
        byte[] changed = new String(encrypted, StandardCharsets.UTF_8)
                .replaceFirst("type: secret", "type: changed").getBytes(StandardCharsets.UTF_8);
        SopsService service = service(CLASSIC);

        SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(changed));

        assertThat(e.getMessage(), containsString("MAC mismatch"));
    }

    private void assertDecrypted(SopsService service) throws IOException {
        byte[] decrypted = service.decrypt(encrypted);

        assertEquals(TOKEN, mapper.readTree(decrypted).at("/cloud-deploy-sa-token/data/secret").asText());
        assertFalse(service.isEncrypted(decrypted));
    }

    private static SopsService service(String keys) {
        SopsService service = new SopsService();
        service.ageKeys = Optional.ofNullable(keys);
        service.sopsBinary = "sops";
        return service;
    }

    static void assumeSopsAvailable() {
        boolean available;
        try {
            available = new ProcessBuilder("sops", "--version").redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0;
        } catch (IOException e) {
            available = false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            available = false;
        }
        if (System.getenv("CI") != null) {
            assertTrue(available, "sops is not on PATH in CI; check that the workflow uses .github/actions/install-sops");
        } else {
            assumeTrue(available, "sops is not on PATH");
        }
    }
}
