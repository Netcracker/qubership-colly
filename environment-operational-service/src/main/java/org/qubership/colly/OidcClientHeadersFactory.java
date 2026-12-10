package org.qubership.colly;

import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.eclipse.microprofile.rest.client.ext.ClientHeadersFactory;

import static jakarta.ws.rs.core.HttpHeaders.AUTHORIZATION;

/**
 * ClientHeadersFactory for operational-service. It keeps no state and picks the
 * {@code Authorization} header in this order:
 * <ol>
 *   <li>an {@code Authorization} header the caller set on the client method itself
 *       (see {@link InventoryServiceM2mClient}): the caller's decision is final;</li>
 *   <li>the user's bearer token of the incoming request;</li>
 *   <li>the client credentials token of this service.</li>
 * </ol>
 */
@ApplicationScoped
public class OidcClientHeadersFactory implements ClientHeadersFactory {

    private static final String BEARER_PREFIX = "Bearer ";

    @Inject
    M2mTokenProvider tokens;

    @Override
    public MultivaluedMap<String, String> update(MultivaluedMap<String, String> incomingHeaders,
                                                 MultivaluedMap<String, String> clientOutgoingHeaders) {
        MultivaluedMap<String, String> result = new MultivaluedHashMap<>();

        // The caller chose the token explicitly (M2M call); it wins over the user's token
        // so that the decision of the calling code is never silently replaced.
        String explicit = clientOutgoingHeaders == null ? null : clientOutgoingHeaders.getFirst(AUTHORIZATION);
        if (explicit != null && !explicit.isEmpty()) {
            result.add(AUTHORIZATION, explicit);
            return result;
        }

        // Otherwise propagate the user's token from the incoming request
        if (incomingHeaders != null && incomingHeaders.containsKey(AUTHORIZATION)) {
            String authHeader = incomingHeaders.getFirst(AUTHORIZATION);
            if (authHeader != null && authHeader.startsWith(BEARER_PREFIX)) {
                result.add(AUTHORIZATION, authHeader);
                Log.debugf("Propagating user token to inventory-service");
                return result;
            }
        }

        // Fall back to client credentials flow for service-to-service calls
        String accessToken = tokens.keycloakToken();
        if (accessToken != null && !accessToken.isEmpty()) {
            result.add(AUTHORIZATION, BEARER_PREFIX + accessToken);
            Log.debugf("Propagating service access token via client credentials");
        } else {
            Log.warn("Failed to obtain access token via client credentials");
        }
        return result;
    }
}
