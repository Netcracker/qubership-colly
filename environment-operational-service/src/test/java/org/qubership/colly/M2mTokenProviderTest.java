package org.qubership.colly;

import io.quarkus.oidc.client.OidcClients;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Plain unit test (no @QuarkusTest): reading the projected ServiceAccount token.
 */
class M2mTokenProviderTest {

    @TempDir
    Path tempDir;

    private Path tokenFile;

    @BeforeEach
    void setUp() throws Exception {
        tokenFile = tempDir.resolve("token");
        Files.writeString(tokenFile, "k8s-token\n");
    }

    private M2mTokenProvider provider(M2mAuthMode mode) {
        return new M2mTokenProvider(mock(OidcClients.class), mode, tokenFile);
    }

    @Test
    void legacy_mode_has_no_service_account_token() {
        assertEquals(Optional.empty(), provider(M2mAuthMode.LEGACY).serviceAccountToken());
    }

    @Test
    void hybrid_switches_to_client_credentials_after_rejection() {
        M2mTokenProvider provider = provider(M2mAuthMode.HYBRID);
        provider.serviceAccountTokenRejected();
        assertEquals(Optional.empty(), provider.serviceAccountToken());
    }

    @Test
    void k8s_keeps_the_service_account_token_after_rejection() {
        M2mTokenProvider provider = provider(M2mAuthMode.K8S);
        provider.serviceAccountTokenRejected();
        assertEquals(Optional.of("k8s-token"), provider.serviceAccountToken());
    }

    @Test
    void reads_and_trims_the_token() {
        assertEquals(Optional.of("k8s-token"), provider(M2mAuthMode.HYBRID).serviceAccountToken());
    }

    @Test
    void picks_up_a_rotated_token_without_restart() throws Exception {
        M2mTokenProvider provider = provider(M2mAuthMode.HYBRID);
        provider.serviceAccountToken();
        Files.writeString(tokenFile, "rotated-token");
        assertEquals(Optional.of("rotated-token"), provider.serviceAccountToken());
    }

    @Test
    void hybrid_without_token_file_returns_empty() throws Exception {
        Files.delete(tokenFile);
        assertEquals(Optional.empty(), provider(M2mAuthMode.HYBRID).serviceAccountToken());
    }

    @Test
    void k8s_without_token_file_fails() throws Exception {
        Files.delete(tokenFile);
        M2mTokenProvider provider = provider(M2mAuthMode.K8S);
        assertThrows(IllegalStateException.class, provider::serviceAccountToken);
    }
}
