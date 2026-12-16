package it.tlom.party;

public record PartyGoal(String id, String partyCampaignId, String missionId, String name, String description,
    int position, int rewardAmount, String createdAt) {}
