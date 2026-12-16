package it.tlom.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_campaign_goal")
class PartyGoalEntity {
    @Id String id;
    @Column(name = "party_campaign_id") String partyCampaignId;
    @Column(name = "mission_id") String missionId;
    String name;
    String description;
    int position;
    @Column(name = "reward_amount") int rewardAmount;
    @Column(name = "created_at") String createdAt;

    protected PartyGoalEntity() {
    }

    PartyGoalEntity(PartyGoal goal) {
        id = goal.id();
        partyCampaignId = goal.partyCampaignId();
        missionId = goal.missionId();
        name = goal.name();
        description = goal.description();
        position = goal.position();
        rewardAmount = goal.rewardAmount();
        createdAt = goal.createdAt();
    }

    PartyGoal toModel() {
        return new PartyGoal(id, partyCampaignId, missionId, name, description, position, rewardAmount, createdAt);
    }
}
