package it.tlom.party;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

@Path("/api/v1/me/parties")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class MyPartiesRest {
    @Inject PartyService partyService;

    @GET
    public List<PartyService.PartySummary> myParties() {
        return partyService.myParties();
    }
}
