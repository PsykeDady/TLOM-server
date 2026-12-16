package it.tlom.player;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/v1/me")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class PlayerRest {
    @Inject PlayerService playerService;
    @Inject PlayerResetService resetService;

    @GET
    public Player currentPlayer() {
        return playerService.currentPlayer();
    }

    @PUT
    @Path("/avatar")
    @Consumes(MediaType.APPLICATION_JSON)
    @Transactional
    public Player updateAvatar(AvatarRequest request) {
        return playerService.updateCurrentPlayerAvatar(request == null ? null : request.avatar());
    }

    /**
     * Deletes the progress of the current player (packages, goals, wallet, purchases, parties) but keeps the identity.
     */
    @DELETE
    public Response resetCurrentPlayer() {
        resetService.resetCurrentPlayer();
        return Response.noContent().build();
    }

    public record AvatarRequest(Player.Avatar avatar) {}
}
