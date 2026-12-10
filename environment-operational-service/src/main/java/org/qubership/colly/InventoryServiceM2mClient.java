package org.qubership.colly;

import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.WebApplicationException;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.qubership.colly.cloudpassport.ClusterInfo;

import java.util.List;
import java.util.Optional;

/**
 * Calls the envgene-inventory-service as this service, not on behalf of a user
 * (startup and scheduled sync). The token is picked here, per {@code M2M_AUTH_MODE},
 * and handed to the REST client as an explicit {@code Authorization} header, which the
 * header factory never replaces, so no state is shared between the factory and the caller.
 * {@code legacy} keeps the call as it was: the factory adds the client credentials token.
 * <p>
 * Calls made while serving a user request go through {@link EnvgeneInventoryServiceRest}
 * directly and carry the user's token.
 */
@ApplicationScoped
public class InventoryServiceM2mClient {

    private final EnvgeneInventoryServiceRest inventoryService;
    private final M2mTokenProvider tokens;

    @Inject
    public InventoryServiceM2mClient(@RestClient EnvgeneInventoryServiceRest inventoryService,
                                     M2mTokenProvider tokens) {
        this.inventoryService = inventoryService;
        this.tokens = tokens;
    }

    /**
     * {@code legacy}: the call as before, the header factory adds the Keycloak token.
     * {@code hybrid}: the ServiceAccount token; if the peer answers 401 (not migrated yet)
     * the call is repeated once with the Keycloak token. {@code k8s}: the ServiceAccount
     * token only. The call is idempotent, so repeating it is safe.
     */
    public List<ClusterInfo> getClusterInfos() {
        M2mAuthMode mode = tokens.mode();
        if (mode == M2mAuthMode.LEGACY) {
            return inventoryService.getClusterInfos();
        }
        Optional<String> serviceAccountToken = tokens.serviceAccountToken();
        if (serviceAccountToken.isEmpty()) {
            return getClusterInfosWithKeycloakToken();
        }
        try {
            return inventoryService.getClusterInfos(bearer(serviceAccountToken.get()));
        } catch (WebApplicationException e) {
            if (mode != M2mAuthMode.HYBRID || e.getResponse().getStatus() != 401) {
                throw e;
            }
            Log.info("inventory-service rejected the ServiceAccount token, retrying with client credentials");
            return getClusterInfosWithKeycloakToken();
        }
    }

    private List<ClusterInfo> getClusterInfosWithKeycloakToken() {
        // Explicit, so the result does not depend on whether a user request is in scope
        String keycloakToken = tokens.keycloakToken();
        if (keycloakToken == null || keycloakToken.isEmpty()) {
            Log.warn("Failed to obtain access token via client credentials");
            return inventoryService.getClusterInfos();
        }
        return inventoryService.getClusterInfos(bearer(keycloakToken));
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }
}
