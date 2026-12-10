package org.qubership.colly;

import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Plain unit test (no @QuarkusTest): the header factory picks the user token, then
 * an explicit header, then the client credentials token. The token provider is stubbed.
 */
class OidcClientHeadersFactoryTest {

    private M2mTokenProvider tokens;
    private OidcClientHeadersFactory factory;

    @BeforeEach
    void setUp() {
        tokens = mock(M2mTokenProvider.class);
        when(tokens.keycloakToken()).thenReturn("kc-token");
        factory = new OidcClientHeadersFactory();
        factory.tokens = tokens;
    }

    private static MultivaluedMap<String, String> headers(String authorization) {
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        if (authorization != null) {
            headers.add("Authorization", authorization);
        }
        return headers;
    }

    private String authorization(MultivaluedMap<String, String> incoming, MultivaluedMap<String, String> outgoing) {
        return factory.update(incoming, outgoing).getFirst("Authorization");
    }

    @Test
    void propagates_user_token() {
        assertEquals("Bearer user-token", authorization(headers("Bearer user-token"), headers(null)));
    }

    @Test
    void explicit_header_wins_over_user_token() {
        assertEquals("Bearer k8s-token", authorization(headers("Bearer user-token"), headers("Bearer k8s-token")));
    }

    @Test
    void explicit_header_is_kept_when_there_is_no_user_token() {
        assertEquals("Bearer k8s-token", authorization(headers(null), headers("Bearer k8s-token")));
    }

    @Test
    void falls_back_to_client_credentials_token() {
        assertEquals("Bearer kc-token", authorization(headers(null), headers(null)));
    }

    @Test
    void non_bearer_incoming_header_is_ignored() {
        assertEquals("Bearer kc-token", authorization(headers("Basic dXNlcjpwdw=="), headers(null)));
    }

    @Test
    void null_incoming_headers_are_tolerated() {
        assertEquals("Bearer kc-token", authorization(null, null));
    }

    @Test
    void no_header_when_client_credentials_token_is_unavailable() {
        when(tokens.keycloakToken()).thenReturn(null);
        assertNull(authorization(headers(null), headers(null)));
    }
}
