package it.tlom.party;

public record
    PartyCampaign(String id, String partyId, String name, String createdByPlayerId, String createdAt, String revision) {
}
