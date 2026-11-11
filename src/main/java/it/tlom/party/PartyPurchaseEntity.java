package it.tlom.party;

import it.tlom.packagecontent.ActivityPackage;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Table;

@Entity
@Table(name = "party_purchase")
class PartyPurchaseEntity {
    @Id String id;
    @Column(name = "party_id") String partyId;
    @Column(name = "player_id") String playerId;
    @Column(name = "request_id") String requestId;
    @Column(name = "store_id") String storeId;
    @Column(name = "store_item_id") String storeItemId;
    @Column(name = "price_currency_id") String priceCurrencyId;
    @Column(name = "price_amount") int priceAmount;
    @Column(name = "purchased_at") String purchasedAt;

    protected PartyPurchaseEntity() { }

    PartyPurchaseEntity(PartyPurchase purchase) {
        id = purchase.id();
        partyId = purchase.partyId();
        playerId = purchase.playerId();
        requestId = purchase.requestId();
        storeId = purchase.storeId();
        storeItemId = purchase.storeItemId();
        priceCurrencyId = purchase.price().currencyId();
        priceAmount = purchase.price().amount();
        purchasedAt = purchase.purchasedAt();
    }

    PartyPurchase toModel() {
        return new PartyPurchase(id, requestId, partyId, playerId, storeId, storeItemId,
                new ActivityPackage.Price(priceCurrencyId, priceAmount), purchasedAt);
    }
}
