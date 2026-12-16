package it.tlom.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_campaign_mission")
class PartyMissionEntity {
    @Id String id;
    @Column(name = "party_campaign_id") String partyCampaignId;
    String name;
    @Column(name = "created_at") String createdAt;

    protected PartyMissionEntity() {
    }

    PartyMissionEntity(PartyMission mission) {
        id = mission.id();
        partyCampaignId = mission.partyCampaignId();
        name = mission.name();
        createdAt = mission.createdAt();
    }

    PartyMission toModel() {
        return new PartyMission(id, partyCampaignId, name, createdAt);
    }
}
