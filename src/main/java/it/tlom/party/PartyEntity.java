package it.tlom.party;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "parties")
class PartyEntity {
    @Id String id;
    String name;
    @Column(name = "created_by_player_id") String createdByPlayerId;
    @Column(name = "created_at") String createdAt;
    String revision;
    @Column(name = "join_code") String joinCode;

    protected PartyEntity() {
    }

    PartyEntity(Party party) {
        id = party.id();
        name = party.name();
        createdByPlayerId = party.createdByPlayerId();
        createdAt = party.createdAt();
        revision = party.revision();
        joinCode = party.joinCode();
    }

    Party toModel() {
        return new Party(id, name, createdByPlayerId, createdAt, revision, joinCode);
    }
}
