package it.tlom.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_membership")
class PartyMembershipEntity {
    @Id String id;
    @Column(name = "party_id") String partyId;
    @Column(name = "player_id") String playerId;
    @Column(name = "joined_at") String joinedAt;

    protected PartyMembershipEntity() {
    }

    PartyMembershipEntity(String id, String partyId, String playerId, String joinedAt) {
        this.id = id;
        this.partyId = partyId;
        this.playerId = playerId;
        this.joinedAt = joinedAt;
    }

    PartyMembership toModel() {
        return new PartyMembership(partyId, playerId, joinedAt);
    }
}
