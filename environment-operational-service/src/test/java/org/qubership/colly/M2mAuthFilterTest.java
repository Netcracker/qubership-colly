package org.qubership.colly;

import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientResponseContext;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Plain unit test (no @QuarkusTest): which token the filter adds and when it reports
 * a rejected ServiceAccount token. The token provider and the contexts are mocks.
 */
class M2mAuthFilterTest {

    private M2mTokenProvider tokens;
    private M2mAuthFilter filter;
    private MultivaluedMap<String, Object> headers;
    private ClientRequestContext request;

    @BeforeEach
    void setUp() {
        tokens = mock(M2mTokenProvider.class);
        when(tokens.keycloakToken()).thenReturn("kc-token");
        filter = new M2mAuthFilter(() -> tokens);
        headers = new MultivaluedHashMap<>();
        request = mock(ClientRequestContext.class);
        when(request.getHeaders()).thenReturn(headers);
    }

    private ClientResponseContext response(int status) {
        ClientResponseContext response = mock(ClientResponseContext.class);
        when(response.getStatus()).thenReturn(status);
        return response;
    }

    /** Returns the property the request half stored, as the real context would. */
    private Object storedProperty() {
        ArgumentCaptor<String> name = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object> value = ArgumentCaptor.forClass(Object.class);
        verify(request).setProperty(name.capture(), value.capture());
        when(request.getProperty(name.getValue())).thenReturn(value.getValue());
        return value.getValue();
    }

    @Test
    void user_token_is_left_untouched() {
        headers.putSingle("Authorization", "Bearer user-token");

        filter.filter(request);

        assertEquals("Bearer user-token", headers.getFirst("Authorization"));
        verify(tokens, never()).serviceAccountToken();
    }

    @Test
    void sends_service_account_token_when_available() {
        when(tokens.serviceAccountToken()).thenReturn(Optional.of("k8s-token"));

        filter.filter(request);

        assertEquals("Bearer k8s-token", headers.getFirst("Authorization"));
    }

    @Test
    void sends_client_credentials_token_otherwise() {
        when(tokens.serviceAccountToken()).thenReturn(Optional.empty());

        filter.filter(request);

        assertEquals("Bearer kc-token", headers.getFirst("Authorization"));
        verify(request, never()).setProperty(anyString(), any());
    }

    @Test
    void no_header_when_client_credentials_token_is_missing() {
        when(tokens.serviceAccountToken()).thenReturn(Optional.empty());
        when(tokens.keycloakToken()).thenReturn(null);

        filter.filter(request);

        assertNull(headers.getFirst("Authorization"));
    }

    @Test
    void reports_401_to_service_account_token() {
        when(tokens.serviceAccountToken()).thenReturn(Optional.of("k8s-token"));
        filter.filter(request);
        storedProperty();

        filter.filter(request, response(401));

        verify(tokens).serviceAccountTokenRejected();
    }

    @Test
    void ignores_other_statuses_of_service_account_token() {
        when(tokens.serviceAccountToken()).thenReturn(Optional.of("k8s-token"));
        filter.filter(request);
        storedProperty();

        filter.filter(request, response(403));

        verify(tokens, never()).serviceAccountTokenRejected();
    }

    @Test
    void ignores_401_to_other_tokens() {
        headers.putSingle("Authorization", "Bearer user-token");
        filter.filter(request);

        filter.filter(request, response(401));

        verify(tokens, never()).serviceAccountTokenRejected();
    }
}
