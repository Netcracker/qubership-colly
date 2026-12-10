package org.qubership.colly;

import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.qubership.colly.cloudpassport.ClusterInfo;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * Plain unit test (no @QuarkusTest): which token the M2M call carries per M2M_AUTH_MODE
 * and the hybrid-mode 401 retry. The REST client and the token provider are mocks.
 */
class InventoryServiceM2mClientTest {

    private static final List<ClusterInfo> RESULT = List.of();

    private EnvgeneInventoryServiceRest rest;
    private M2mTokenProvider tokens;
    private InventoryServiceM2mClient client;

    @BeforeEach
    void setUp() {
        rest = mock(EnvgeneInventoryServiceRest.class);
        tokens = mock(M2mTokenProvider.class);
        when(tokens.serviceAccountToken()).thenReturn(Optional.of("k8s-token"));
        when(tokens.keycloakToken()).thenReturn("kc-token");
        client = new InventoryServiceM2mClient(rest, tokens);
    }

    private static WebApplicationException status(int status) {
        return new WebApplicationException(Response.status(status).build());
    }

    @Test
    void legacy_mode_leaves_the_token_to_the_headers_factory() {
        when(tokens.mode()).thenReturn(M2mAuthMode.LEGACY);
        when(rest.getClusterInfos()).thenReturn(RESULT);

        assertEquals(RESULT, client.getClusterInfos());

        verify(rest).getClusterInfos();
        verify(tokens, never()).serviceAccountToken();
        verifyNoMoreInteractions(rest);
    }

    @Test
    void hybrid_mode_sends_service_account_token() {
        when(tokens.mode()).thenReturn(M2mAuthMode.HYBRID);
        when(rest.getClusterInfos("Bearer k8s-token")).thenReturn(RESULT);

        assertEquals(RESULT, client.getClusterInfos());

        verify(rest).getClusterInfos("Bearer k8s-token");
        verifyNoMoreInteractions(rest);
    }

    @Test
    void k8s_mode_sends_service_account_token() {
        when(tokens.mode()).thenReturn(M2mAuthMode.K8S);
        when(rest.getClusterInfos("Bearer k8s-token")).thenReturn(RESULT);

        assertEquals(RESULT, client.getClusterInfos());

        verify(rest).getClusterInfos("Bearer k8s-token");
        verifyNoMoreInteractions(rest);
    }

    @Test
    void hybrid_401_is_retried_once_with_client_credentials() {
        when(tokens.mode()).thenReturn(M2mAuthMode.HYBRID);
        when(rest.getClusterInfos("Bearer k8s-token")).thenThrow(status(401));
        when(rest.getClusterInfos("Bearer kc-token")).thenReturn(RESULT);

        assertEquals(RESULT, client.getClusterInfos());

        verify(rest).getClusterInfos("Bearer k8s-token");
        verify(rest).getClusterInfos("Bearer kc-token");
        verifyNoMoreInteractions(rest);
    }

    @Test
    void hybrid_second_401_propagates() {
        when(tokens.mode()).thenReturn(M2mAuthMode.HYBRID);
        when(rest.getClusterInfos("Bearer k8s-token")).thenThrow(status(401));
        when(rest.getClusterInfos("Bearer kc-token")).thenThrow(status(401));

        WebApplicationException e = assertThrows(WebApplicationException.class, client::getClusterInfos);

        assertEquals(401, e.getResponse().getStatus());
    }

    @Test
    void hybrid_401_without_client_credentials_token_retries_without_header() {
        when(tokens.mode()).thenReturn(M2mAuthMode.HYBRID);
        when(tokens.keycloakToken()).thenReturn(null);
        when(rest.getClusterInfos("Bearer k8s-token")).thenThrow(status(401));
        when(rest.getClusterInfos()).thenReturn(RESULT);

        assertEquals(RESULT, client.getClusterInfos());

        verify(rest).getClusterInfos();
    }

    @Test
    void hybrid_non_401_is_not_retried() {
        when(tokens.mode()).thenReturn(M2mAuthMode.HYBRID);
        when(rest.getClusterInfos("Bearer k8s-token")).thenThrow(status(503));

        WebApplicationException e = assertThrows(WebApplicationException.class, client::getClusterInfos);

        assertEquals(503, e.getResponse().getStatus());
        verify(rest, never()).getClusterInfos();
    }

    @Test
    void k8s_401_is_not_retried() {
        when(tokens.mode()).thenReturn(M2mAuthMode.K8S);
        when(rest.getClusterInfos("Bearer k8s-token")).thenThrow(status(401));

        assertThrows(WebApplicationException.class, client::getClusterInfos);

        verify(rest, never()).getClusterInfos();
    }

    @Test
    void hybrid_without_readable_token_uses_client_credentials() {
        when(tokens.mode()).thenReturn(M2mAuthMode.HYBRID);
        when(tokens.serviceAccountToken()).thenReturn(Optional.empty());
        when(rest.getClusterInfos("Bearer kc-token")).thenReturn(RESULT);

        assertEquals(RESULT, client.getClusterInfos());

        verify(rest).getClusterInfos("Bearer kc-token");
        verifyNoMoreInteractions(rest);
    }

    @Test
    void k8s_without_readable_token_fails_and_sends_nothing() {
        when(tokens.mode()).thenReturn(M2mAuthMode.K8S);
        when(tokens.serviceAccountToken()).thenThrow(new IllegalStateException("no token"));

        assertThrows(IllegalStateException.class, client::getClusterInfos);

        verifyNoMoreInteractions(rest);
    }

    @Test
    void a_failed_call_leaves_no_state_for_the_next_one() {
        when(tokens.mode()).thenReturn(M2mAuthMode.HYBRID);
        when(rest.getClusterInfos("Bearer k8s-token")).thenThrow(status(401)).thenReturn(RESULT);
        when(rest.getClusterInfos("Bearer kc-token")).thenReturn(RESULT);

        client.getClusterInfos();
        client.getClusterInfos();

        // 1st call: SA token, 401, Keycloak. 2nd call: SA token again, nothing remembered or leaked.
        verify(rest, times(2)).getClusterInfos("Bearer k8s-token");
        verify(rest, times(1)).getClusterInfos("Bearer kc-token");
    }
}
