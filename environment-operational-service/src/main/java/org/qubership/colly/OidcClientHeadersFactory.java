package org.qubership.colly;

import io.quarkus.logging.Log;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import org.eclipse.microprofile.rest.client.ext.ClientHeadersFactory;

/**
 * ClientHeadersFactory for operational-service that propagates the user's token
 * of the incoming request. When there is no user token (e.g., startup and scheduled
 * sync) it sets nothing, and {@link M2mAuthFilter} adds the service-to-service token.
 */
@ApplicationScoped
public class OidcClientHeadersFactory implements ClientHeadersFactory {

    @Override
    public MultivaluedMap<String, String> update(MultivaluedMap<String, String> incomingHeaders,
                                                 MultivaluedMap<String, String> clientOutgoingHeaders) {
        MultivaluedMap<String, String> result = new MultivaluedHashMap<>();

        if (incomingHeaders != null && incomingHeaders.containsKey("Authorization")) {
            String authHeader = incomingHeaders.getFirst("Authorization");
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                result.add("Authorization", authHeader);
                Log.debugf("Propagating user token to inventory-service");
            }
        }
        return result;
    }
}
