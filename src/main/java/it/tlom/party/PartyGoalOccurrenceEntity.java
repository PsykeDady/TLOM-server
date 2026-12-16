package it.tlom.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_goal_occurrence")
class PartyGoalOccurrenceEntity {
    @Id String id;
    @Column(name = "party_goal_id") String partyGoalId;
    String status;

    protected PartyGoalOccurrenceEntity() {
    }

    PartyGoalOccurrenceEntity(PartyGoalOccurrence occurrence) {
        id = occurrence.id();
        partyGoalId = occurrence.goalId();
        status = occurrence.status();
    }

    PartyGoalOccurrence toModel() {
        return new PartyGoalOccurrence(id, partyGoalId, status);
    }
}
