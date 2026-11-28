package it.tlom.dev;

import io.quarkus.arc.profile.IfBuildProfile;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Development-only endpoint: not registered in production builds (build profile gate) and it also answers 404
 * when tlom.dev-tools.enabled is off. Remove this package and the property once the game has real data.
 */
@IfBuildProfile(anyOf = {"dev", "test"})
@Path("/api/v1/dev")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class DevResetRest {
    @Inject DevResetService service;

    @POST
    @Path("/database/reset")
    public Response resetDatabase() {
        service.resetEverything();
        return Response.noContent().build();
    }
}
