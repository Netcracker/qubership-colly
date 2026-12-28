package org.qubership.colly;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit checks that do not run the sops binary. Real decryption with keys, wrong or malformed keys
 * and changed files is covered by the functional tests in {@code tests/functional/}.
 */
class SopsServiceTest {

    private static final Path ENCRYPTED_CREDS = Path.of("..", "tests", "functional", "fixtures", "encrypted-instance",
            "environments", "encrypted-cluster", "cloud-passport", "encrypted-cluster-creds.yml");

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
    void decrypt_withoutKey_namesTheProperty() {
        for (String keys : new String[]{null, "", " \n"}) {
            SopsService service = service(keys);
            SopsDecryptionException e = assertThrows(SopsDecryptionException.class, () -> service.decrypt(encrypted));
            assertThat(e.getMessage(), containsString("colly.eis.sops.age-keys"));
        }
    }

    private static SopsService service(String keys) {
        SopsService service = new SopsService();
        service.ageKeys = Optional.ofNullable(keys);
        service.sopsBinary = "sops";
        return service;
    }
}
