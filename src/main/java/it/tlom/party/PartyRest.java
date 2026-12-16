package it.tlom.party;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;

@Path("/api/v1/parties")
@Produces(MediaType.APPLICATION_JSON)
@Authenticated
public class PartyRest {
    @Inject PartyService partyService;
    @Inject PartyEconomyService partyEconomyService;

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    public Response create(CreatePartyRequest request) {
        PartyService.PartyDetails details = partyService.create(request == null ? null : request.name());
        return Response.status(Response.Status.CREATED).entity(details).build();
    }

    @POST
    @Path("/join")
    @Consumes(MediaType.APPLICATION_JSON)
    public PartyService.PartyDetails join(JoinPartyRequest request) {
        return partyService.join(request == null ? null : request.code());
    }

    @GET
    @Path("/{partyId}")
    public PartyService.PartyDetails details(@PathParam("partyId") String partyId) {
        return partyService.details(partyId);
    }

    @POST
    @Path("/{partyId}/campaigns")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response createCampaign(@PathParam("partyId") String partyId, CreateCampaignRequest request) {
        PartyService.PartyCampaignDetails details =
            partyService.createCampaign(partyId, request == null ? null : request.name());
        return Response.status(Response.Status.CREATED).entity(details).build();
    }

    @GET
    @Path("/{partyId}/campaigns")
    public List<PartyService.PartyCampaignSummary> campaigns(@PathParam("partyId") String partyId) {
        return partyService.campaigns(partyId);
    }

    @GET
    @Path("/{partyId}/campaigns/{campaignId}")
    public PartyService.PartyCampaignDetails campaignDetails(
        @PathParam("partyId") String partyId, @PathParam("campaignId") String campaignId) {
        return partyService.campaignDetails(partyId, campaignId);
    }

    @POST
    @Path("/{partyId}/campaigns/{campaignId}/missions")
    @Consumes(MediaType.APPLICATION_JSON)
    public Response createMission(@PathParam("partyId") String partyId, @PathParam("campaignId") String campaignId,
        CreateMissionRequest request) {
        List<PartyService.GoalInput> goals = request == null || request.goals() == null
            ? null
            : request.goals()
                  .stream()
                  .map(goal -> new PartyService.GoalInput(goal.name(), goal.description(), goal.rewardAmount()))
                  .toList();
        PartyService.PartyCampaignDetails details =
            partyService.createMission(partyId, campaignId, request == null ? null : request.name(), goals);
        return Response.status(Response.Status.CREATED).entity(details).build();
    }

    @POST
    @Path("/{partyId}/campaigns/{campaignId}/occurrences/{occurrenceId}/complete")
    public PartyService.PartyCampaignDetails completeOccurrence(@PathParam("partyId") String partyId,
        @PathParam("campaignId") String campaignId, @PathParam("occurrenceId") String occurrenceId) {
        return partyService.completeOccurrence(partyId, campaignId, occurrenceId);
    }

    @GET
    @Path("/{partyId}/wallet")
    public PartyEconomyService.PartyWalletResponse wallet(@PathParam("partyId") String partyId) {
        return partyEconomyService.wallet(partyId);
    }

    @GET
    @Path("/{partyId}/stores")
    public PartyEconomyService.PartyStoreCatalog stores(@PathParam("partyId") String partyId) {
        return partyEconomyService.stores(partyId);
    }

    @POST
    @Path("/{partyId}/stores/{storeId}/purchases")
    @Consumes(MediaType.APPLICATION_JSON)
    public PartyEconomyService.PartyPurchaseResult purchase(
        @PathParam("partyId") String partyId, @PathParam("storeId") String storeId, PurchaseRequest request) {
        return partyEconomyService.purchase(partyId, storeId, request == null ? null : request.storeItemId(),
            request == null ? null : request.requestId());
    }

    public record CreatePartyRequest(String name) {}

    public record JoinPartyRequest(String code) {}

    public record CreateCampaignRequest(String name) {}

    public record CreateMissionRequest(String name, List<CreateGoalRequest> goals) {}

    public record CreateGoalRequest(String name, String description, Integer rewardAmount) {}

    public record PurchaseRequest(String storeItemId, String requestId) {}
}
