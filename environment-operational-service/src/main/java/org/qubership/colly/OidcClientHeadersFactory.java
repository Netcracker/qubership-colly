package org.qubership.colly;

import io.quarkus.logging.Log;
import io.quarkus.oidc.client.OidcClient;
import io.quarkus.oidc.client.Tokens;
import io.quarkus.oidc.client.OidcClients;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.rest.client.ext.ClientHeadersFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * ClientHeadersFactory for operational-service that propagates user tokens
 * and falls back to service-to-service (M2M) authentication when no user token
 * is present (e.g., for scheduled tasks).
 * <p>
 * The M2M token depends on {@code M2M_AUTH_MODE}: {@code legacy} uses the OIDC
 * Client Credentials flow, {@code hybrid} and {@code k8s} use the pod's projected
 * ServiceAccount token. In {@code hybrid} mode a 401 answer to the ServiceAccount
 * token is retried once with the Client Credentials token, see
 * {@link #retryWithKeycloakOn401(Supplier)}.
 */
@ApplicationScoped
public class OidcClientHeadersFactory implements ClientHeadersFactory {

    public enum M2mAuthMode { LEGACY, HYBRID, K8S }

    // The factory runs on the calling thread while the request is built, so the
    // caller can read back which token went out and ask for a Keycloak retry.
    private static final ThreadLocal<Boolean> KUBERNETES_TOKEN_SENT = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> FORCE_KEYCLOAK = new ThreadLocal<>();

    @Inject
    OidcClients oidcClients;

    @ConfigProperty(name = "m2m.auth.mode", defaultValue = "legacy")
    M2mAuthMode m2mAuthMode;

    @ConfigProperty(name = "colly.m2m.kubernetes-token-file", defaultValue = "/var/run/secrets/tokens/netcracker/token")
    Path kubernetesTokenFile;

    @Override
    public MultivaluedMap<String, String> update(MultivaluedMap<String, String> incomingHeaders,
                                                 MultivaluedMap<String, String> clientOutgoingHeaders) {
        MultivaluedMap<String, String> result = new MultivaluedHashMap<>();
        KUBERNETES_TOKEN_SENT.remove();

        // First, try to propagate the user's token from incoming request
        if (incomingHeaders != null && incomingHeaders.containsKey("Authorization")) {
            String authHeader = incomingHeaders.getFirst("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                result.add("Authorization", authHeader);
                Log.debugf("Propagating user token to inventory-service");
                return result;
            }
        }

        if (m2mAuthMode != M2mAuthMode.LEGACY && !Boolean.TRUE.equals(FORCE_KEYCLOAK.get())) {
            try {
                result.add("Authorization", "Bearer " + Files.readString(kubernetesTokenFile).trim());
                KUBERNETES_TOKEN_SENT.set(m2mAuthMode == M2mAuthMode.HYBRID);
                return result;
            } catch (Exception e) {
                if (m2mAuthMode == M2mAuthMode.K8S) {
                    throw new IllegalStateException("M2M_AUTH_MODE=k8s but the ServiceAccount token cannot be read from "
                            + kubernetesTokenFile, e);
                }
                Log.warnf(e, "Failed to read the ServiceAccount token from %s, using client credentials", kubernetesTokenFile);
            }
        }

        // Fall back to client credentials flow for service-to-service calls (e.g., scheduled tasks)
        String accessToken = keycloakToken();
        if (accessToken != null && !accessToken.isEmpty()) {
            result.add("Authorization", "Bearer " + accessToken);
            Log.debugf("Propagating service access token via client credentials");
        } else {
            Log.warn("Failed to obtain access token via client credentials");
        }
        return result;
    }

    String keycloakToken() {
        try {
            // Get the named OIDC client configured for service-to-service calls
            OidcClient oidcClient = oidcClients.getClient("service-client");
            Tokens tokens = oidcClient.getTokens().await().indefinitely();
            return tokens.getAccessToken();
        } catch (Exception e) {
            Log.errorf(e, "Failed to obtain access token via client credentials");
            return null;
        }
    }

    /**
     * Runs an idempotent inventory-service call. If it was sent with the ServiceAccount
     * token in hybrid mode and the peer answered 401 (peer not migrated yet), it is
     * re-sent once with the client credentials token. Other failures propagate as is.
     */
    static <T> T retryWithKeycloakOn401(Supplier<T> call) {
        try {
            return call.get();
        } catch (WebApplicationException e) {
            if (e.getResponse().getStatus() != 401 || !Boolean.TRUE.equals(KUBERNETES_TOKEN_SENT.get())) {
                throw e;
            }
            Log.info("inventory-service rejected the ServiceAccount token, retrying with client credentials");
            FORCE_KEYCLOAK.set(true);
            try {
                return call.get();
            } finally {
                FORCE_KEYCLOAK.remove();
            }
        } finally {
            KUBERNETES_TOKEN_SENT.remove();
        }
    }
}
