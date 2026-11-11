package it.tlom.challenge;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

@Path("/api/v1/me/challenges")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class MyChallengesRest {
    @Inject ChallengeService challengeService;

    @GET
    public List<ChallengeService.ChallengeResponse> challenges() {
        return challengeService.challenges();
    }
}
