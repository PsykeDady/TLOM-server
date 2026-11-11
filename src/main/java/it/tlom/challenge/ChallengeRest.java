package it.tlom.challenge;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

@Path("/api/v1/challenges")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class ChallengeRest {
    @Inject ChallengeService challengeService;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response create(CreateChallengeRequest request) {
        ChallengeService.ChallengeResponse challenge = challengeService.create(
                request == null ? null : request.name(),
                request == null ? null : request.checkpointSeconds(),
                request == null ? null : request.checkpointRewardXp());
        return Response.status(Response.Status.CREATED).entity(challenge).build();
    }

    @PUT
    @Path("/{challengeId}/checkpoint")
    @Consumes(MediaType.APPLICATION_JSON)
    public ChallengeService.ChallengeResponse configureCheckpoint(@PathParam("challengeId") String challengeId, CheckpointRequest request) {
        return challengeService.configureCheckpoint(challengeId,
                request == null ? null : request.checkpointSeconds(),
                request == null ? null : request.checkpointRewardXp());
    }

    @POST
    @Path("/{challengeId}/checkpoint/claim")
    public ChallengeService.ClaimResponse claimCheckpoint(@PathParam("challengeId") String challengeId) {
        return challengeService.claimCheckpoint(challengeId);
    }

    @POST
    @Path("/{challengeId}/break")
    public ChallengeService.BreakResponse breakRun(@PathParam("challengeId") String challengeId) {
        return challengeService.breakRun(challengeId);
    }

    public record CreateChallengeRequest(String name, Long checkpointSeconds, Integer checkpointRewardXp) { }
    public record CheckpointRequest(Long checkpointSeconds, Integer checkpointRewardXp) { }
}
