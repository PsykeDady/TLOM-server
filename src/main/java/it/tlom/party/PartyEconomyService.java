package it.tlom.party;

import it.tlom.packagecontent.ActivityPackage;
import it.tlom.player.PlayerIdentityService;
import it.tlom.shared.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import jakarta.ws.rs.core.Response;

/**
 * Party-owned economy: shared Wallet (Ledger projection), shared Store and member purchases.
 * Independent from every Player's Personal economy: no operation here touches Ledger/Wallet/Purchase of a Player.
 */
@ApplicationScoped
public class PartyEconomyService {
    public static final String PARTY_CURRENCY_ID = "party::currency::party-coin";
    private static final String PARTY_CURRENCY_NAME = "Party Coin";
    private static final String PARTY_CURRENCY_SYMBOL = "◈";
    public static final String PARTY_STORE_ID = "party::store::party-store";
    private static final String PARTY_STORE_NAME = "Party Store";

    private static final ActivityPackage.StoreItem PARTY_SNACK =
        new ActivityPackage.StoreItem("party::store-item::party-snack", "Party Snack", "A small shared treat.",
            new ActivityPackage.Price(PARTY_CURRENCY_ID, 3));
    private static final ActivityPackage.StoreItem PARTY_BANNER =
        new ActivityPackage.StoreItem("party::store-item::party-banner", "Party Banner",
            "A banner for the shared hall.", new ActivityPackage.Price(PARTY_CURRENCY_ID, 5));
    private static final ActivityPackage.StoreItem PARTY_FEAST =
        new ActivityPackage.StoreItem("party::store-item::party-feast", "Party Feast", "A feast for the whole Party.",
            new ActivityPackage.Price(PARTY_CURRENCY_ID, 10));
    private static final ActivityPackage.Store PARTY_STORE = new ActivityPackage.Store(
        PARTY_STORE_ID, PARTY_STORE_NAME, List.of(PARTY_SNACK.id(), PARTY_BANNER.id(), PARTY_FEAST.id()));

    @Inject PartyRepository repository;
    @Inject PlayerIdentityService identityService;

    public PartyWalletResponse wallet(String partyId) {
        requireMember(partyId, identityService.currentPlayer().id());
        List<PartyWalletBalance> balances = List.of(new PartyWalletBalance(PARTY_CURRENCY_ID, PARTY_CURRENCY_NAME,
            PARTY_CURRENCY_SYMBOL, repository.partyWalletBalance(partyId, PARTY_CURRENCY_ID)));
        return new PartyWalletResponse(balances, repository.partyLedgerCount(partyId));
    }

    public PartyStoreCatalog stores(String partyId) {
        requireMember(partyId, identityService.currentPlayer().id());
        return new PartyStoreCatalog(
            List.of(PARTY_STORE), PARTY_STORE.itemIds().stream().map(PartyEconomyService::storeItemById).toList());
    }

    @Transactional
    public PartyPurchaseResult purchase(String partyId, String storeId, String storeItemId, String requestId) {
        String playerId = identityService.currentPlayer().id();
        requireMember(partyId, playerId);
        if (storeItemId == null || storeItemId.isBlank() || requestId == null || requestId.isBlank()) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_PURCHASE_REQUEST");
        }
        repository.lockParty(partyId);
        PartyPurchase previousPurchase = repository.findPartyPurchase(partyId, requestId);
        if (previousPurchase != null)
            return new PartyPurchaseResult(previousPurchase, wallet(partyId));

        if (!PARTY_STORE_ID.equals(storeId)) {
            throw new ApiException(Response.Status.NOT_FOUND, "STORE_NOT_FOUND");
        }
        ActivityPackage.StoreItem item = storeItemById(storeItemId);
        if (!PARTY_STORE.itemIds().contains(item.id())) {
            throw new ApiException(Response.Status.BAD_REQUEST, "STORE_ITEM_NOT_IN_STORE");
        }
        ActivityPackage.Price price = item.price();
        if (price.currencyId() == null || price.currencyId().isBlank() || price.amount() <= 0) {
            throw new ApiException(Response.Status.BAD_REQUEST, "INVALID_PURCHASE_REQUEST");
        }
        if (repository.partyWalletBalance(partyId, price.currencyId()) < price.amount()) {
            throw new ApiException(Response.Status.CONFLICT, "INSUFFICIENT_FUNDS");
        }

        PartyPurchase purchase = new PartyPurchase("party-purchase-" + UUID.randomUUID(), requestId, partyId, playerId,
            PARTY_STORE_ID, item.id(), price, Instant.now().toString());
        repository.addPartyPurchase(purchase);
        String sourceKey = "PARTY_PURCHASE:" + purchase.id();
        repository.addPartyLedger(partyId,
            new PartyRepository.PartyLedgerState(
                sourceKey, price.currencyId(), -price.amount(), "PURCHASE", purchase.id(), sourceKey));
        return new PartyPurchaseResult(purchase, wallet(partyId));
    }

    private void requireMember(String partyId, String playerId) {
        if (!repository.isMember(partyId, playerId)) {
            throw new ApiException(Response.Status.NOT_FOUND, "PARTY_NOT_FOUND");
        }
    }

    private static ActivityPackage.StoreItem storeItemById(String storeItemId) {
        if (PARTY_SNACK.id().equals(storeItemId))
            return PARTY_SNACK;
        if (PARTY_BANNER.id().equals(storeItemId))
            return PARTY_BANNER;
        if (PARTY_FEAST.id().equals(storeItemId))
            return PARTY_FEAST;
        throw new ApiException(Response.Status.NOT_FOUND, "STORE_ITEM_NOT_FOUND");
    }

    public record PartyWalletBalance(String currencyId, String name, String symbol, int balance) {}

    public record PartyWalletResponse(List<PartyWalletBalance> balances, int ledgerEntryCount) {}

    public record PartyStoreCatalog(List<ActivityPackage.Store> stores, List<ActivityPackage.StoreItem> storeItems) {}

    public record PartyPurchaseResult(PartyPurchase purchase, PartyWalletResponse wallet) {}
}
