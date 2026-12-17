package org.qubership.colly;

import io.quarkus.arc.Unremovable;
import io.quarkus.logging.Log;
import io.quarkus.oidc.client.OidcClient;
import io.quarkus.oidc.client.OidcClients;
import io.quarkus.oidc.client.Tokens;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Source of the tokens this service uses for service-to-service (M2M) calls.
 * Holds the configured {@link M2mAuthMode}; an unsupported value fails the
 * startup because the config injection cannot be converted. In {@code hybrid}
 * mode it also remembers that the inventory-service rejected the ServiceAccount
 * token, until the service restarts.
 * <p>
 * {@link M2mAuthFilter} looks it up programmatically, so it must not be removed as unused.
 */
@ApplicationScoped
@Unremovable
public class M2mTokenProvider {

    private final OidcClients oidcClients;
    private final M2mAuthMode mode;
    private final Path kubernetesTokenFile;
    private final AtomicBoolean serviceAccountTokenRejected = new AtomicBoolean();

    @Inject
    public M2mTokenProvider(
            OidcClients oidcClients,
            @ConfigProperty(name = "m2m.auth.mode", defaultValue = "legacy") M2mAuthMode mode,
            @ConfigProperty(name = "colly.m2m.kubernetes-token-file",
                    defaultValue = "/var/run/secrets/tokens/netcracker/token") Path kubernetesTokenFile) {
        this.oidcClients = oidcClients;
        this.mode = mode;
        this.kubernetesTokenFile = kubernetesTokenFile;
    }

    /**
     * Reads the projected ServiceAccount token. The file is read on every call because
     * the kubelet rotates it in place.
     *
     * @return the token; empty in {@code legacy} mode, after the peer rejected it in
     * {@code hybrid} mode, or when it cannot be read in {@code hybrid} mode
     * @throws IllegalStateException when it cannot be read in {@code k8s} mode, where
     *                               there is nothing to fall back to
     */
    Optional<String> serviceAccountToken() {
        if (mode == M2mAuthMode.LEGACY || serviceAccountTokenRejected.get()) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readString(kubernetesTokenFile).trim());
        } catch (Exception e) {
            if (mode == M2mAuthMode.K8S) {
                throw new IllegalStateException("M2M_AUTH_MODE=k8s but the ServiceAccount token cannot be read from "
                        + kubernetesTokenFile, e);
            }
            Log.warnf("Failed to read the ServiceAccount token from %s (%s), using client credentials",
                    kubernetesTokenFile, e.toString());
            return Optional.empty();
        }
    }

    /**
     * The inventory-service answered 401 to the ServiceAccount token. In {@code hybrid}
     * mode the following calls use the client credentials token; {@code k8s} mode has
     * nothing to fall back to and keeps the ServiceAccount token.
     */
    // shortcut: any 401 switches hybrid to Keycloak until restart, even a transient one; add a retry window if that bites
    void serviceAccountTokenRejected() {
        if (mode == M2mAuthMode.HYBRID && serviceAccountTokenRejected.compareAndSet(false, true)) {
            Log.warn("inventory-service rejected the ServiceAccount token, using client credentials from now on");
        }
    }

    /**
     * @return the client credentials access token of this deployment's service client,
     * or {@code null} when it cannot be obtained
     */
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
}
