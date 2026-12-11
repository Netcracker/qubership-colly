package org.qubership.colly;

import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plain unit test (no @QuarkusTest): the factory only propagates the user's token.
 */
class OidcClientHeadersFactoryTest {

    private final OidcClientHeadersFactory factory = new OidcClientHeadersFactory();

    private MultivaluedMap<String, String> update(String incomingAuthorization) {
        MultivaluedMap<String, String> incoming = new MultivaluedHashMap<>();
        if (incomingAuthorization != null) {
            incoming.add("Authorization", incomingAuthorization);
        }
        return factory.update(incoming, new MultivaluedHashMap<>());
    }

    @Test
    void propagates_user_token() {
        assertEquals("Bearer user-token", update("Bearer user-token").getFirst("Authorization"));
    }

    @Test
    void no_user_token_sets_nothing() {
        assertTrue(update(null).isEmpty());
    }

    @Test
    void non_bearer_authorization_header_is_ignored() {
        assertTrue(update("Basic dXNlcjpwdw==").isEmpty());
    }
}
