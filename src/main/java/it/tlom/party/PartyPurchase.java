package it.tlom.party;

import it.tlom.packagecontent.ActivityPackage;

public record PartyPurchase(String id, String requestId, String partyId, String playerId, String storeId,
                            String storeItemId, ActivityPackage.Price price, String purchasedAt) { }
