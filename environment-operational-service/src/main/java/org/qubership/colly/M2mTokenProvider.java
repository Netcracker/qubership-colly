package org.qubership.colly;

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

/**
 * Source of the tokens this service uses for service-to-service (M2M) calls.
 * Holds the configured {@link M2mAuthMode}; an unsupported value fails the
 * startup because the config injection cannot be converted.
 */
@ApplicationScoped
public class M2mTokenProvider {

    private final OidcClients oidcClients;
    private final M2mAuthMode mode;
    private final Path kubernetesTokenFile;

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

    M2mAuthMode mode() {
        return mode;
    }

    /**
     * Reads the projected ServiceAccount token. The file is read on every call because
     * the kubelet rotates it in place.
     *
     * @return the token, or empty when it cannot be read in {@code hybrid} mode
     * @throws IllegalStateException when it cannot be read in {@code k8s} mode, where
     *                               there is nothing to fall back to
     */
    Optional<String> serviceAccountToken() {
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
