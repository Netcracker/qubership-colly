package org.qubership.colly;

import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.annotation.RegisterClientHeaders;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import org.qubership.colly.cloudpassport.ClusterInfo;

import java.util.List;

@RegisterRestClient(configKey = "envgene-inventory-service")
@RegisterClientHeaders(OidcClientHeadersFactory.class)
@Path("/colly/v2/inventory-service")
public interface EnvgeneInventoryServiceRest {

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("/internal/cluster-infos")
    List<ClusterInfo> getClusterInfos();

    /**
     * Same call with an explicit {@code Authorization} header. Used by
     * {@link InventoryServiceM2mClient}; user requests use {@link #getClusterInfos()}.
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("/internal/cluster-infos")
    List<ClusterInfo> getClusterInfos(@HeaderParam("Authorization") String authorization);

}
