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

    private M2mTokenProvider provider;

    @BeforeEach
    void setUp() throws Exception {
        provider = new M2mTokenProvider();
        provider.oidcClients = mock(OidcClients.class);
        provider.kubernetesTokenFile = tempDir.resolve("token");
        Files.writeString(provider.kubernetesTokenFile, "k8s-token\n");
    }

    @Test
    void reads_and_trims_the_token() {
        provider.mode = M2mAuthMode.HYBRID;
        assertEquals(Optional.of("k8s-token"), provider.serviceAccountToken());
    }

    @Test
    void picks_up_a_rotated_token_without_restart() throws Exception {
        provider.mode = M2mAuthMode.HYBRID;
        provider.serviceAccountToken();
        Files.writeString(provider.kubernetesTokenFile, "rotated-token");
        assertEquals(Optional.of("rotated-token"), provider.serviceAccountToken());
    }

    @Test
    void hybrid_without_token_file_returns_empty() throws Exception {
        Files.delete(provider.kubernetesTokenFile);
        provider.mode = M2mAuthMode.HYBRID;
        assertEquals(Optional.empty(), provider.serviceAccountToken());
    }

    @Test
    void k8s_without_token_file_fails() throws Exception {
        Files.delete(provider.kubernetesTokenFile);
        provider.mode = M2mAuthMode.K8S;
        assertThrows(IllegalStateException.class, provider::serviceAccountToken);
    }
}
