package org.qubership.colly;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.qubership.colly.OidcClientHeadersFactory.M2mAuthMode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Plain unit test (no @QuarkusTest): token selection per M2M_AUTH_MODE and the
 * hybrid-mode 401 retry. The client credentials call is stubbed.
 */
class OidcClientHeadersFactoryTest {

    @TempDir
    Path tempDir;

    private OidcClientHeadersFactory factory;

    @BeforeEach
    void setUp() throws Exception {
        factory = new OidcClientHeadersFactory() {
            @Override
            String keycloakToken() {
                return "kc-token";
            }
        };
        factory.kubernetesTokenFile = tempDir.resolve("token");
        Files.writeString(factory.kubernetesTokenFile, "k8s-token\n");
    }

    private String authorization(MultivaluedMap<String, String> incoming) {
        return factory.update(incoming, new MultivaluedHashMap<>()).getFirst("Authorization");
    }

    private String m2mAuthorization() {
        return authorization(new MultivaluedHashMap<>());
    }

    @Test
    void propagates_user_token_in_every_mode() {
        MultivaluedMap<String, String> incoming = new MultivaluedHashMap<>();
        incoming.add("Authorization", "Bearer user-token");
        for (M2mAuthMode mode : M2mAuthMode.values()) {
            factory.m2mAuthMode = mode;
            assertEquals("Bearer user-token", authorization(incoming), mode.name());
        }
    }

    @Test
    void legacy_mode_sends_client_credentials_token() {
        factory.m2mAuthMode = M2mAuthMode.LEGACY;
        assertEquals("Bearer kc-token", m2mAuthorization());
    }

    @Test
    void hybrid_and_k8s_modes_send_service_account_token() {
        factory.m2mAuthMode = M2mAuthMode.HYBRID;
        assertEquals("Bearer k8s-token", m2mAuthorization());
        factory.m2mAuthMode = M2mAuthMode.K8S;
        assertEquals("Bearer k8s-token", m2mAuthorization());
    }

    @Test
    void hybrid_mode_without_token_file_falls_back_to_client_credentials() throws Exception {
        Files.delete(factory.kubernetesTokenFile);
        factory.m2mAuthMode = M2mAuthMode.HYBRID;
        assertEquals("Bearer kc-token", m2mAuthorization());
    }

    @Test
    void k8s_mode_without_token_file_fails() throws Exception {
        Files.delete(factory.kubernetesTokenFile);
        factory.m2mAuthMode = M2mAuthMode.K8S;
        assertThrows(IllegalStateException.class, this::m2mAuthorization);
    }

    @Test
    void non_bearer_authorization_header_is_ignored() {
        factory.m2mAuthMode = M2mAuthMode.LEGACY;
        MultivaluedMap<String, String> incoming = new MultivaluedHashMap<>();
        incoming.add("Authorization", "Basic dXNlcjpwdw==");
        assertEquals("Bearer kc-token", authorization(incoming));
    }

    /** Simulates the REST client: builds the headers, then answers with the given statuses in turn. */
    private List<String> callWithStatuses(MultivaluedMap<String, String> incoming, int... statuses) {
        List<String> sent = new ArrayList<>();
        assertThrowsOrReturns(() -> OidcClientHeadersFactory.retryWithKeycloakOn401(() -> {
            sent.add(authorization(incoming));
            int status = statuses[sent.size() - 1];
            if (status != 200) {
                throw new WebApplicationException(Response.status(status).build());
            }
            return "ok";
        }));
        return sent;
    }

    private static void assertThrowsOrReturns(Runnable call) {
        try {
            call.run();
        } catch (WebApplicationException ignored) {
            // the sent headers are what the tests assert
        }
    }

    @Test
    void hybrid_401_is_retried_once_with_client_credentials() {
        factory.m2mAuthMode = M2mAuthMode.HYBRID;
        assertEquals(List.of("Bearer k8s-token", "Bearer kc-token"),
                callWithStatuses(new MultivaluedHashMap<>(), 401, 200));
    }

    @Test
    void hybrid_second_401_propagates() {
        factory.m2mAuthMode = M2mAuthMode.HYBRID;
        WebApplicationException e = assertThrows(WebApplicationException.class,
                () -> OidcClientHeadersFactory.retryWithKeycloakOn401(() -> {
                    m2mAuthorization();
                    throw new WebApplicationException(Response.status(401).build());
                }));
        assertEquals(401, e.getResponse().getStatus());
    }

    @Test
    void k8s_401_is_not_retried() {
        factory.m2mAuthMode = M2mAuthMode.K8S;
        assertEquals(List.of("Bearer k8s-token"), callWithStatuses(new MultivaluedHashMap<>(), 401));
    }

    @Test
    void user_token_401_is_not_retried() {
        factory.m2mAuthMode = M2mAuthMode.HYBRID;
        MultivaluedMap<String, String> incoming = new MultivaluedHashMap<>();
        incoming.add("Authorization", "Bearer user-token");
        assertEquals(List.of("Bearer user-token"), callWithStatuses(incoming, 401));
    }

    @Test
    void hybrid_non_401_is_not_retried() {
        factory.m2mAuthMode = M2mAuthMode.HYBRID;
        assertEquals(List.of("Bearer k8s-token"), callWithStatuses(new MultivaluedHashMap<>(), 404));
    }

    @Test
    void retry_state_does_not_leak_to_the_next_call() {
        factory.m2mAuthMode = M2mAuthMode.HYBRID;
        callWithStatuses(new MultivaluedHashMap<>(), 401, 200);
        assertEquals("Bearer k8s-token", m2mAuthorization());
    }
}
