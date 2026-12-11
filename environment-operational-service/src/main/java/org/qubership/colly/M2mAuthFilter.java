package org.qubership.colly;

import io.quarkus.arc.Arc;
import io.quarkus.logging.Log;
import jakarta.ws.rs.client.ClientRequestContext;
import jakarta.ws.rs.client.ClientRequestFilter;
import jakarta.ws.rs.client.ClientResponseContext;
import jakarta.ws.rs.client.ClientResponseFilter;

import java.util.Optional;
import java.util.function.Supplier;

import static jakarta.ws.rs.core.HttpHeaders.AUTHORIZATION;

/**
 * Service-to-service (M2M) authentication of the envgene-inventory-service client.
 * <p>
 * A request that already carries a user token is left as is: the default client headers
 * factory copies it from the incoming request ({@code propagateHeaders=Authorization} in
 * {@code application.properties}) and runs before this filter. Any other request gets the
 * projected ServiceAccount token, or the client credentials token in {@code legacy} mode,
 * see {@link M2mTokenProvider}.
 * <p>
 * In {@code hybrid} mode a 401 answer to the ServiceAccount token switches the client
 * to client credentials: the failed call is not repeated, the next one (the scheduled
 * sync runs every minute) goes out with the Keycloak token. The request and response
 * halves share the request context, so no state is kept between threads.
 */
public class M2mAuthFilter implements ClientRequestFilter, ClientResponseFilter {

    private static final String SERVICE_ACCOUNT_TOKEN_SENT = "org.qubership.colly.m2m.serviceAccountTokenSent";

    private final Supplier<M2mTokenProvider> tokens;

    public M2mAuthFilter() {
        this(() -> Arc.container().instance(M2mTokenProvider.class).get());
    }

    M2mAuthFilter(Supplier<M2mTokenProvider> tokens) {
        this.tokens = tokens;
    }

    @Override
    public void filter(ClientRequestContext request) {
        if (request.getHeaders().containsKey(AUTHORIZATION)) {
            return;
        }
        M2mTokenProvider provider = tokens.get();
        Optional<String> serviceAccountToken = provider.serviceAccountToken();
        if (serviceAccountToken.isPresent()) {
            request.getHeaders().putSingle(AUTHORIZATION, "Bearer " + serviceAccountToken.get());
            request.setProperty(SERVICE_ACCOUNT_TOKEN_SENT, Boolean.TRUE);
            return;
        }
        String keycloakToken = provider.keycloakToken();
        if (keycloakToken != null && !keycloakToken.isEmpty()) {
            request.getHeaders().putSingle(AUTHORIZATION, "Bearer " + keycloakToken);
            Log.debugf("Propagating service access token via client credentials");
        } else {
            Log.warn("Failed to obtain access token via client credentials");
        }
    }

    @Override
    public void filter(ClientRequestContext request, ClientResponseContext response) {
        if (response.getStatus() == 401 && request.getProperty(SERVICE_ACCOUNT_TOKEN_SENT) != null) {
            tokens.get().serviceAccountTokenRejected();
        }
    }
}
