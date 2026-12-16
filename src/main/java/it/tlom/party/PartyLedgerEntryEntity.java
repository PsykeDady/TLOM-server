package it.tlom.party;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_ledger_entry")
class PartyLedgerEntryEntity {
    @Id String id;
    @Column(name = "party_id") String partyId;
    @Column(name = "currency_id") String currencyId;
    int amount;
    @Column(name = "source_type") String sourceType;
    @Column(name = "source_id") String sourceId;
    @Column(name = "source_key") String sourceKey;

    protected PartyLedgerEntryEntity() {
    }

    PartyLedgerEntryEntity(String partyId, PartyRepository.PartyLedgerState state) {
        id = state.id();
        this.partyId = partyId;
        currencyId = state.currencyId();
        amount = state.amount();
        sourceType = state.sourceType();
        sourceId = state.sourceId();
        sourceKey = state.sourceKey();
    }

    PartyRepository.PartyLedgerState toModel() {
        return new PartyRepository.PartyLedgerState(id, currencyId, amount, sourceType, sourceId, sourceKey);
    }
}
