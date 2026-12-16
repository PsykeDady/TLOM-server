package it.tlom.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_campaign")
class PartyCampaignEntity {
    @Id String id;
    @Column(name = "party_id") String partyId;
    String name;
    @Column(name = "created_by_player_id") String createdByPlayerId;
    @Column(name = "created_at") String createdAt;
    String revision;

    protected PartyCampaignEntity() {
    }

    PartyCampaignEntity(PartyCampaign campaign) {
        id = campaign.id();
        partyId = campaign.partyId();
        name = campaign.name();
        createdByPlayerId = campaign.createdByPlayerId();
        createdAt = campaign.createdAt();
        revision = campaign.revision();
    }

    PartyCampaign toModel() {
        return new PartyCampaign(id, partyId, name, createdByPlayerId, createdAt, revision);
    }
}
