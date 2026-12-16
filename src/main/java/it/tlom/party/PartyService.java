package it.tlom.party;

import it.tlom.player.Player;
import it.tlom.player.PlayerIdentityService;
import it.tlom.player.PlayerRepository;
import it.tlom.shared.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.core.Response;

@ApplicationScoped
public class PartyService {
    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_REWARD_AMOUNT = 1_000_000;

    @Inject PartyRepository repository;
    @Inject PlayerIdentityService identityService;
    @Inject PlayerRepository playerRepository;

    @Transactional
    public PartyDetails create(String name) {
        String playerId = identityService.currentPlayer().id();
        if (name == null || name.isBlank() || name.trim().length() > MAX_NAME_LENGTH) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_PARTY_REQUEST");
        }
        String createdAt = Instant.now().toString();
        Party party = new Party(
            "party-" + UUID.randomUUID(), name.trim(), playerId, createdAt, "1", UUID.randomUUID().toString());
        repository.addParty(party);
        repository.addMembership(party.id(), playerId, createdAt);
        return toDetails(party, playerId);
    }

    public List<PartySummary> myParties() {
        String playerId = identityService.currentPlayer().id();
        return repository.findByPlayerId(playerId)
            .stream()
            .map(party
                -> new PartySummary(party.id(), party.name(), party.createdAt(),
                    party.createdByPlayerId().equals(playerId), repository.memberCount(party.id())))
            .toList();
    }

    public PartyDetails details(String partyId) {
        String playerId = identityService.currentPlayer().id();
        Party party = repository.findById(partyId);
        if (party == null || !repository.isMember(partyId, playerId)) {
            throw new ApiException(Response.Status.NOT_FOUND, "PARTY_NOT_FOUND");
        }
        return toDetails(party, playerId);
    }

    @Transactional
    public PartyDetails join(String code) {
        String playerId = identityService.currentPlayer().id();
        if (code == null || code.isBlank()) {
            throw new ApiException(Response.Status.NOT_FOUND, "INVALID_JOIN_CODE");
        }
        Party party = repository.findByJoinCode(code.trim());
        if (party == null) {
            throw new ApiException(Response.Status.NOT_FOUND, "INVALID_JOIN_CODE");
        }
        repository.addMembershipIfMissing(party.id(), playerId, Instant.now().toString());
        return toDetails(party, playerId);
    }

    @Transactional
    public PartyCampaignDetails createCampaign(String partyId, String name) {
        String playerId = identityService.currentPlayer().id();
        requireMember(partyId, playerId);
        if (name == null || name.isBlank() || name.trim().length() > MAX_NAME_LENGTH) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_CAMPAIGN_REQUEST");
        }
        String createdAt = Instant.now().toString();
        PartyCampaign campaign =
            new PartyCampaign("party-campaign-" + UUID.randomUUID(), partyId, name.trim(), playerId, createdAt, "1");
        repository.addCampaign(campaign);
        return toCampaignDetails(campaign, playerId);
    }

    public List<PartyCampaignSummary> campaigns(String partyId) {
        String playerId = identityService.currentPlayer().id();
        requireMember(partyId, playerId);
        return repository.findCampaignsByPartyId(partyId)
            .stream()
            .map(campaign
                -> new PartyCampaignSummary(campaign.id(), campaign.name(), campaign.createdAt(),
                    campaign.createdByPlayerId().equals(playerId)))
            .toList();
    }

    public PartyCampaignDetails campaignDetails(String partyId, String campaignId) {
        String playerId = identityService.currentPlayer().id();
        requireMember(partyId, playerId);
        return toCampaignDetails(requireCampaign(partyId, campaignId), playerId);
    }

    @Transactional
    public PartyCampaignDetails createMission(String partyId, String campaignId, String name, List<GoalInput> goals) {
        String playerId = identityService.currentPlayer().id();
        requireMember(partyId, playerId);
        PartyCampaign campaign = requireCampaign(partyId, campaignId);
        if (name == null || name.isBlank() || name.trim().length() > MAX_NAME_LENGTH) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_MISSION_REQUEST");
        }
        if (goals == null || goals.isEmpty()) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_MISSION_REQUEST");
        }
        List<GoalInput> validatedGoals =
            goals.stream()
                .map(goal -> {
                    String goalName = goal.name() == null ? "" : goal.name().trim();
                    String description = goal.description() == null ? "" : goal.description().trim();
                    int rewardAmount = goal.rewardAmount() == null ? 0 : goal.rewardAmount();
                    if (goalName.isBlank() || goalName.length() > MAX_NAME_LENGTH || rewardAmount < 0
                        || rewardAmount > MAX_REWARD_AMOUNT) {
                        throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_MISSION_REQUEST");
                    }
                    return new GoalInput(goalName, description, rewardAmount);
                })
                .toList();
        String createdAt = Instant.now().toString();
        PartyMission mission =
            new PartyMission("party-mission-" + UUID.randomUUID(), campaignId, name.trim(), createdAt);
        repository.addMission(mission);
        for (int position = 0; position < validatedGoals.size(); position++) {
            GoalInput goal = validatedGoals.get(position);
            PartyGoal partyGoal = new PartyGoal("party-goal-" + UUID.randomUUID(), campaignId, mission.id(),
                goal.name(), goal.description(), position, goal.rewardAmount(), createdAt);
            repository.addGoal(partyGoal);
            repository.addOccurrence(
                new PartyGoalOccurrence("party-occurrence-" + UUID.randomUUID(), partyGoal.id(), "PENDING"));
        }
        return toCampaignDetails(campaign, playerId);
    }

    @Transactional
    public PartyCampaignDetails completeOccurrence(String partyId, String campaignId, String occurrenceId) {
        String playerId = identityService.currentPlayer().id();
        requireMember(partyId, playerId);
        PartyCampaign campaign = requireCampaign(partyId, campaignId);
        PartyGoalOccurrence occurrence = repository.findOccurrence(occurrenceId, true);
        if (occurrence == null) {
            throw new ApiException(Response.Status.NOT_FOUND, "PARTY_OCCURRENCE_NOT_FOUND");
        }
        PartyGoal goal = repository.findGoalById(occurrence.goalId());
        if (goal == null || !goal.partyCampaignId().equals(campaignId)) {
            throw new ApiException(Response.Status.NOT_FOUND, "PARTY_OCCURRENCE_NOT_FOUND");
        }
        if ("PENDING".equals(occurrence.status())) {
            repository.completeOccurrence(occurrenceId);
            if (goal.rewardAmount() > 0) {
                String sourceKey = "PARTY_GOAL_OCCURRENCE:" + occurrence.id();
                if (!repository.hasPartyLedgerSource(campaign.partyId(), sourceKey)) {
                    repository.addPartyLedger(campaign.partyId(),
                        new PartyRepository.PartyLedgerState(sourceKey, PartyEconomyService.PARTY_CURRENCY_ID,
                            goal.rewardAmount(), "PARTY_GOAL_OCCURRENCE", occurrence.id(), sourceKey));
                }
            }
        }
        return toCampaignDetails(campaign, playerId);
    }

    private void requireMember(String partyId, String playerId) {
        if (!repository.isMember(partyId, playerId)) {
            throw new ApiException(Response.Status.NOT_FOUND, "PARTY_NOT_FOUND");
        }
    }

    private PartyCampaign requireCampaign(String partyId, String campaignId) {
        PartyCampaign campaign = repository.findCampaignById(campaignId);
        if (campaign == null || !campaign.partyId().equals(partyId)) {
            throw new ApiException(Response.Status.NOT_FOUND, "PARTY_CAMPAIGN_NOT_FOUND");
        }
        return campaign;
    }

    private PartyCampaignDetails toCampaignDetails(PartyCampaign campaign, String playerId) {
        Map<String, List<PartyGoal>> goalsByMission = repository.findGoalsByCampaignId(campaign.id())
                                                          .stream()
                                                          .collect(Collectors.groupingBy(PartyGoal::missionId));
        Map<String, List<PartyGoalOccurrence>> occurrencesByGoal =
            repository.findOccurrencesByCampaignId(campaign.id())
                .stream()
                .collect(Collectors.groupingBy(PartyGoalOccurrence::goalId));
        List<PartyMissionDetails> missions =
            repository.findMissionsByCampaignId(campaign.id())
                .stream()
                .map(mission -> {
                    List<PartyGoalDetails> goals =
                        goalsByMission.getOrDefault(mission.id(), List.of())
                            .stream()
                            .map(goal -> {
                                List<PartyOccurrence> occurrences =
                                    occurrencesByGoal.getOrDefault(goal.id(), List.of())
                                        .stream()
                                        .map(occurrence -> new PartyOccurrence(occurrence.id(), occurrence.status()))
                                        .toList();
                                return new PartyGoalDetails(
                                    goal.id(), goal.name(), goal.description(), goal.rewardAmount(), occurrences);
                            })
                            .toList();
                    return new PartyMissionDetails(mission.id(), mission.name(), goals);
                })
                .toList();
        return new PartyCampaignDetails(campaign.id(), campaign.partyId(), campaign.name(),
            campaign.createdByPlayerId(), campaign.createdAt(), campaign.revision(),
            campaign.createdByPlayerId().equals(playerId), missions);
    }

    private PartyDetails toDetails(Party party, String playerId) {
        List<Member> members =
            repository.memberships(party.id())
                .stream()
                .map(membership -> {
                    Player player = playerRepository.find(membership.playerId());
                    String displayName = player == null ? membership.playerId() : player.displayName();
                    Player.Avatar avatar = player == null
                        ? new Player.Avatar("body-farmer", "eyes-brown", "top-farmer", "hair-short", "hair-short",
                              "face-clean", "hair-brown", "skin-medium", "hat-none", "lower-farmer", "shoes-brown",
                              "weapon-none")
                        : player.avatar();
                    return new Member(membership.playerId(), displayName, avatar, membership.joinedAt(),
                        membership.playerId().equals(party.createdByPlayerId()));
                })
                .toList();
        return new PartyDetails(party.id(), party.name(), party.createdAt(), party.joinCode(),
            party.createdByPlayerId().equals(playerId), members);
    }

    public record PartySummary(String id, String name, String createdAt, boolean isCreator, int memberCount) {}

    public record PartyDetails(
        String id, String name, String createdAt, String joinCode, boolean isCreator, List<Member> members) {}

    public record
        Member(String playerId, String displayName, Player.Avatar avatar, String joinedAt, boolean isCreator) {}

    public record PartyCampaignSummary(String id, String name, String createdAt, boolean isCreator) {}

    public record PartyCampaignDetails(String id, String partyId, String name, String createdByPlayerId,
        String createdAt, String revision, boolean isCreator, List<PartyMissionDetails> missions) {}

    public record PartyMissionDetails(String id, String name, List<PartyGoalDetails> goals) {}

    public record PartyGoalDetails(
        String id, String name, String description, int rewardAmount, List<PartyOccurrence> occurrences) {}

    public record PartyOccurrence(String id, String status) {}

    public record GoalInput(String name, String description, Integer rewardAmount) {}
}
