package it.tlom;

import it.tlom.journey.JourneyRepository;
import it.tlom.player.PlayerService;
import io.quarkus.test.security.TestSecurity;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;

@QuarkusTest
@TestMethodOrder(OrderAnnotation.class)
class TlomResourceTest {
    private static String playerAId;
    private static String playerAOccurrenceId;
    private static String partyP1Id;
    private static String partyP1JoinCode;
    private static String partyP2Id;
    private static String partyP2JoinCode;
    private static String partyCampaignXId;
    private static String partyMissionId;
    private static String partyGoal1Id;
    private static String partyOccurrence1Id;
    private static String partyGoal2Id;
    private static String partyOccurrence2Id;
    private static String partyEconomyCampaignId;
    private static String partyEconomyOccurrenceId;
    private static String challengeId;
    private static long challengeHighScoreSeconds;
    @Inject JourneyRepository journeyRepository;
    @Inject PlayerService playerService;
    @Inject EntityManager entityManager;

    @Test
    @Order(1)
    void publicContentRemainsPublicAndPersonalApisRequireAuthentication() {
        given().when().get("/api/v1/packages").then().statusCode(200).body("id", hasItem("healthy-lifestyle"));
        given().when().get("/api/v1/me").then().statusCode(401);
        given().header("If-None-Match", "\"1\"").when().get("/api/v1/localization/it").then().statusCode(304);
        given()
            .when()
            .get("/api/v1/localization/unsupported")
            .then()
            .statusCode(200)
            .body("locale", is("en"))
            .body("labels.'game.today.title'", is("Today"));
        given().when().get("/api/v1/parties/any-party").then().statusCode(401);
        given().contentType("application/json").body("{}").when().post("/api/v1/parties").then().statusCode(401);
        given().contentType("application/json").body("{}").when().post("/api/v1/parties/join").then().statusCode(401);
        given().when().get("/api/v1/me/parties").then().statusCode(401);
    }

    @Test
    @Order(2)
    @TestSecurity(user = "new-player")
    void concurrentFirstRequestsProvisionOnePlayer() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            Callable<String> firstRequest =
                () -> given().when().get("/api/v1/me").then().statusCode(200).extract().path("id");
            Callable<String> secondRequest =
                () -> given().when().get("/api/v1/me").then().statusCode(200).extract().path("id");
            var playerIds = executor.invokeAll(java.util.List.of(firstRequest, secondRequest))
                                .stream()
                                .map(future -> {
                                    try {
                                        return future.get();
                                    } catch (Exception exception) {
                                        throw new RuntimeException(exception);
                                    }
                                })
                                .distinct()
                                .toList();
            org.junit.jupiter.api.Assertions.assertEquals(1, playerIds.size());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @Order(3)
    @TestSecurity(user = "player-a")
    void installationCompletionAndWalletAreAuthoritativeAndIdempotent() throws Exception {
        playerAId = given().when().get("/api/v1/me").then().statusCode(200).extract().path("id");
        given().when().get("/api/v1/me").then().statusCode(200).body("id", is(playerAId));
        given()
            .contentType("application/json")
            .body("{\"values\":{}}")
            .when()
            .post("/api/v1/packages/healthy-lifestyle/install")
            .then()
            .statusCode(201)
            .body("configuration.walk-reward", is(1));
        given()
            .when()
            .get("/api/v1/me/stores")
            .then()
            .statusCode(200)
            .body("stores.id", hasItem("healthy-lifestyle::store::healthy-store"))
            .body("stores.itemIds[0][0]", is("healthy-lifestyle::store-item::pizza"))
            .body("storeItems[0].price.currencyId", is("healthy-lifestyle::currency::healthy-coin"));
        given()
            .contentType("application/json")
            .body("{\"storeItemId\":\"healthy-lifestyle::store-item::pizza\",\"requestId\":\"pizza-insufficient\"}")
            .when()
            .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
            .then()
            .statusCode(409)
            .body("code", is("INSUFFICIENT_FUNDS"));
        given().when().get("/api/v1/me/purchases").then().statusCode(200).body("size()", is(0));
        given().when().get("/api/v1/me/journey").then().statusCode(200).body("occurrences[0].status", is("PENDING"));
        String occurrenceId = given().when().get("/api/v1/me/journey").then().extract().path("occurrences[0].id");
        playerAOccurrenceId = occurrenceId;
        // A goal pays its currency AND its experience: the completion produces two ledger entries.
        given()
            .when()
            .post("/api/v1/goal-occurrences/" + occurrenceId + "/complete")
            .then()
            .statusCode(200)
            .body("wallet.balances[0].balance", is(1))
            .body("wallet.balances.find { it.currencyId == 'tlom::currency::xp' }.balance", is(5))
            .body("wallet.ledgerEntryCount", is(2));
        given()
            .when()
            .post("/api/v1/goal-occurrences/" + occurrenceId + "/complete")
            .then()
            .statusCode(200)
            .body("wallet.balances[0].balance", is(1))
            .body("wallet.balances.find { it.currencyId == 'tlom::currency::xp' }.balance", is(5))
            .body("wallet.ledgerEntryCount", is(2));
        String purchaseRequest = "{\"storeItemId\":\"healthy-lifestyle::store-item::pizza\",\"requestId\":\"pizza-1\"}";
        given()
            .contentType("application/json")
            .body(purchaseRequest)
            .when()
            .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
            .then()
            .statusCode(200)
            .body("purchase.price.currencyId", is("healthy-lifestyle::currency::healthy-coin"))
            .body("purchase.price.amount", is(1))
            .body("wallet.balances[0].balance", is(0))
            .body("wallet.ledgerEntryCount", is(3));
        given()
            .contentType("application/json")
            .body(purchaseRequest)
            .when()
            .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
            .then()
            .statusCode(200)
            .body("purchase.requestId", is("pizza-1"))
            .body("wallet.balances[0].balance", is(0))
            .body("wallet.ledgerEntryCount", is(3));
        given()
            .when()
            .get("/api/v1/me/purchases")
            .then()
            .statusCode(200)
            .body("size()", is(1))
            .body("[0].price.amount", is(1));
        entityManager.clear();
        given().when().get("/api/v1/me/journey").then().statusCode(200).body("occurrences[0].status", is("COMPLETED"));
        given()
            .when()
            .get("/api/v1/me/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(0))
            .body("ledgerEntryCount", is(3));
        given()
            .when()
            .get("/api/v1/me/purchases")
            .then()
            .statusCode(200)
            .body("size()", is(1))
            .body("[0].requestId", is("pizza-1"));

        journeyRepository.addLedger(playerService.currentPlayer().id(),
            new JourneyRepository.LedgerState("test-hc-credit", "healthy-lifestyle::currency::healthy-coin", 1, "TEST",
                "test-hc-credit", "TEST:test-hc-credit"));
        given()
            .contentType("application/json")
            .body("{\"storeItemId\":\"healthy-lifestyle::store-item::pizza\",\"requestId\":\"pizza-2\"}")
            .when()
            .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
            .then()
            .statusCode(200)
            .body("wallet.balances[0].balance", is(0));
        given()
            .contentType("application/json")
            .body("{}")
            .when()
            .post("/api/v1/packages/study-focus/install")
            .then()
            .statusCode(201);
        journeyRepository.addLedger(playerService.currentPlayer().id(),
            new JourneyRepository.LedgerState("test-st-credit", "study-focus::currency::study-token", 100, "TEST",
                "test-st-credit", "TEST:test-st-credit"));
        given()
            .contentType("application/json")
            .body("{\"storeItemId\":\"healthy-lifestyle::store-item::pizza\",\"requestId\":\"pizza-wrong-currency\"}")
            .when()
            .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
            .then()
            .statusCode(409)
            .body("code", is("INSUFFICIENT_FUNDS"));
        given()
            .contentType("application/json")
            .body("{\"storeItemId\":\"study-focus::store-item::gaming-break\",\"requestId\":\"wrong-store\"}")
            .when()
            .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
            .then()
            .statusCode(400)
            .body("code", is("STORE_ITEM_NOT_IN_STORE"));
        given().when().get("/api/v1/me/purchases").then().statusCode(200).body("size()", is(2));

        journeyRepository.addLedger(playerService.currentPlayer().id(),
            new JourneyRepository.LedgerState("rollback-fixture", "healthy-lifestyle::currency::healthy-coin", 1,
                "TEST", "rollback-fixture", "PURCHASE:rollback-request"));
        given()
            .contentType("application/json")
            .body("{\"storeItemId\":\"healthy-lifestyle::store-item::pizza\",\"requestId\":\"rollback-request\"}")
            .when()
            .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
            .then()
            .statusCode(500);
        given()
            .when()
            .get("/api/v1/me/purchases")
            .then()
            .statusCode(200)
            .body("requestId", not(hasItem("rollback-request")));

        var executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> firstPurchase = ()
                -> given()
                       .contentType("application/json")
                       .body("{\"storeItemId\":\"healthy-lifestyle::store-item::pizza\",\"requestId\":\"concurrent-"
                           + "pizza-a\"}")
                       .when()
                       .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
                       .statusCode();
            Callable<Integer> secondPurchase = ()
                -> given()
                       .contentType("application/json")
                       .body("{\"storeItemId\":\"healthy-lifestyle::store-item::pizza\",\"requestId\":\"concurrent-"
                           + "pizza-b\"}")
                       .when()
                       .post("/api/v1/stores/healthy-lifestyle::store::healthy-store/purchases")
                       .statusCode();
            var statuses = executor.invokeAll(java.util.List.of(firstPurchase, secondPurchase))
                               .stream()
                               .map(future -> {
                                   try {
                                       return future.get();
                                   } catch (Exception exception) {
                                       throw new RuntimeException(exception);
                                   }
                               })
                               .sorted()
                               .toList();
            org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(200, 409), statuses);
        } finally {
            executor.shutdownNow();
        }
        given()
            .when()
            .get("/api/v1/me/wallet")
            .then()
            .statusCode(200)
            .body("balances.find { it.currencyId == 'healthy-lifestyle::currency::healthy-coin' }.balance", is(0));
    }

    @Test
    @Order(4)
    @TestSecurity(user = "player-b")
    void authenticatedPlayersAreIsolatedAndCannotMutateOtherOccurrences() {
        String playerBId = given().when().get("/api/v1/me").then().statusCode(200).extract().path("id");
        org.junit.jupiter.api.Assertions.assertNotEquals(playerAId, playerBId);
        given()
            .when()
            .get("/api/v1/me/journey")
            .then()
            .statusCode(200)
            .body("installations", empty())
            .body("occurrences", empty());
        given().when().get("/api/v1/me/wallet").then().statusCode(200).body("ledgerEntryCount", is(0));
        given().when().get("/api/v1/me/purchases").then().statusCode(200).body("size()", is(0));
        given()
            .when()
            .post("/api/v1/goal-occurrences/" + playerAOccurrenceId + "/complete")
            .then()
            .statusCode(404)
            .body("code", is("GOAL_OCCURRENCE_NOT_FOUND"));
    }

    @Test
    @Order(5)
    @TestSecurity(user = "player-a")
    void playerACreatesPartiesAndIsCreatorMember() {
        partyP1Id = given()
                        .contentType("application/json")
                        .body("{\"name\":\"Casa Galati\"}")
                        .when()
                        .post("/api/v1/parties")
                        .then()
                        .statusCode(201)
                        .body("name", is("Casa Galati"))
                        .body("isCreator", is(true))
                        .body("members", hasSize(1))
                        .body("members[0].isCreator", is(true))
                        .body("members[0].playerId", is(playerAId))
                        .extract()
                        .path("id");
        partyP1JoinCode =
            given().when().get("/api/v1/parties/" + partyP1Id).then().statusCode(200).extract().path("joinCode");

        partyP2Id = given()
                        .contentType("application/json")
                        .body("{\"name\":\"Studio Crew\"}")
                        .when()
                        .post("/api/v1/parties")
                        .then()
                        .statusCode(201)
                        .extract()
                        .path("id");
        partyP2JoinCode =
            given().when().get("/api/v1/parties/" + partyP2Id).then().statusCode(200).extract().path("joinCode");

        given()
            .when()
            .get("/api/v1/me/parties")
            .then()
            .statusCode(200)
            .body("id", hasItems(partyP1Id, partyP2Id))
            .body("size()", is(2));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id)
            .then()
            .statusCode(200)
            .body("id", is(partyP1Id))
            .body("members", hasSize(1));
    }

    @Test
    @Order(6)
    @TestSecurity(user = "player-b")
    void playerBJoinsPartyAndRemainsIsolatedFromOtherPartiesAndPersonalState() {
        given().when().get("/api/v1/me/parties").then().statusCode(200).body("id", not(hasItem(partyP1Id)));
        given().when().get("/api/v1/parties/" + partyP1Id).then().statusCode(404).body("code", is("PARTY_NOT_FOUND"));
        given().when().get("/api/v1/parties/" + partyP2Id).then().statusCode(404).body("code", is("PARTY_NOT_FOUND"));

        given()
            .contentType("application/json")
            .body("{\"code\":\"" + partyP1JoinCode + "\"}")
            .when()
            .post("/api/v1/parties/join")
            .then()
            .statusCode(200)
            .body("id", is(partyP1Id))
            .body("isCreator", is(false))
            .body("members", hasSize(2));
        given()
            .contentType("application/json")
            .body("{\"code\":\"" + partyP1JoinCode + "\"}")
            .when()
            .post("/api/v1/parties/join")
            .then()
            .statusCode(200)
            .body("members", hasSize(2));

        given().when().get("/api/v1/me/parties").then().statusCode(200).body("id", hasItem(partyP1Id));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id)
            .then()
            .statusCode(200)
            .body("id", is(partyP1Id))
            .body("members", hasSize(2));
        given()
            .when()
            .post("/api/v1/goal-occurrences/" + playerAOccurrenceId + "/complete")
            .then()
            .statusCode(404)
            .body("code", is("GOAL_OCCURRENCE_NOT_FOUND"));
    }

    @Test
    @Order(7)
    @TestSecurity(user = "player-c")
    void playerCJoinsP2AndCannotReadP1() {
        given().when().get("/api/v1/me/parties").then().statusCode(200).body("size()", is(0));
        given().when().get("/api/v1/parties/" + partyP1Id).then().statusCode(404).body("code", is("PARTY_NOT_FOUND"));
        given()
            .contentType("application/json")
            .body("{\"code\":\"" + partyP2JoinCode + "\"}")
            .when()
            .post("/api/v1/parties/join")
            .then()
            .statusCode(200)
            .body("id", is(partyP2Id))
            .body("isCreator", is(false))
            .body("members", hasSize(2));
        given().when().get("/api/v1/parties/" + partyP2Id).then().statusCode(200);
        given().when().get("/api/v1/parties/" + partyP1Id).then().statusCode(404).body("code", is("PARTY_NOT_FOUND"));
    }

    @Test
    @Order(8)
    @TestSecurity(user = "player-d")
    void concurrentJoinAttemptsProduceSingleMembership() throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> firstJoin = ()
                -> given()
                       .contentType("application/json")
                       .body("{\"code\":\"" + partyP1JoinCode + "\"}")
                       .when()
                       .post("/api/v1/parties/join")
                       .statusCode();
            Callable<Integer> secondJoin = ()
                -> given()
                       .contentType("application/json")
                       .body("{\"code\":\"" + partyP1JoinCode + "\"}")
                       .when()
                       .post("/api/v1/parties/join")
                       .statusCode();
            var statuses = executor.invokeAll(java.util.List.of(firstJoin, secondJoin))
                               .stream()
                               .map(future -> {
                                   try {
                                       return future.get();
                                   } catch (Exception exception) {
                                       throw new RuntimeException(exception);
                                   }
                               })
                               .sorted()
                               .toList();
            org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(200, 200), statuses);
        } finally {
            executor.shutdownNow();
        }
        given().when().get("/api/v1/parties/" + partyP1Id).then().statusCode(200).body("members", hasSize(3));
    }

    @Test
    @Order(9)
    @TestSecurity(user = "player-a")
    void invalidJoinCodeAndPartyNameAreRejected() {
        given()
            .contentType("application/json")
            .body("{\"code\":\"does-not-exist\"}")
            .when()
            .post("/api/v1/parties/join")
            .then()
            .statusCode(404)
            .body("code", is("INVALID_JOIN_CODE"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"   \"}")
            .when()
            .post("/api/v1/parties")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_PARTY_REQUEST"));
    }

    @Test
    @Order(10)
    @TestSecurity(user = "player-a")
    void playerACreatesPartyCampaignAndReadsIt() {
        partyCampaignXId = given()
                               .contentType("application/json")
                               .body("{\"name\":\"Casa Galati Sprint\"}")
                               .when()
                               .post("/api/v1/parties/" + partyP1Id + "/campaigns")
                               .then()
                               .statusCode(201)
                               .body("name", is("Casa Galati Sprint"))
                               .body("partyId", is(partyP1Id))
                               .body("isCreator", is(true))
                               .extract()
                               .path("id");

        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns")
            .then()
            .statusCode(200)
            .body("id", hasItem(partyCampaignXId))
            .body("name", hasItem("Casa Galati Sprint"));

        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId)
            .then()
            .statusCode(200)
            .body("id", is(partyCampaignXId))
            .body("partyId", is(partyP1Id))
            .body("isCreator", is(true));

        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/does-not-exist")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_CAMPAIGN_NOT_FOUND"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"   \"}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_CAMPAIGN_REQUEST"));
    }

    @Test
    @Order(11)
    @TestSecurity(user = "player-b")
    void partyMemberSeesPartyCampaignButNotOtherPlayersPersonalCampaign() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns")
            .then()
            .statusCode(200)
            .body("id", hasItem(partyCampaignXId));

        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId)
            .then()
            .statusCode(200)
            .body("id", is(partyCampaignXId))
            .body("isCreator", is(false));

        given()
            .when()
            .get("/api/v1/me/journey")
            .then()
            .statusCode(200)
            .body("campaigns", empty())
            .body("occurrences", empty());
    }

    @Test
    @Order(12)
    @TestSecurity(user = "player-c")
    void nonMemberCannotSeeOrMutatePartyCampaign() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId)
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"Intruder\"}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));

        String p2CampaignId = given()
                                  .contentType("application/json")
                                  .body("{\"name\":\"Studio Sprint\"}")
                                  .when()
                                  .post("/api/v1/parties/" + partyP2Id + "/campaigns")
                                  .then()
                                  .statusCode(201)
                                  .extract()
                                  .path("id");
        given()
            .when()
            .get("/api/v1/parties/" + partyP2Id + "/campaigns")
            .then()
            .statusCode(200)
            .body("id", hasItem(p2CampaignId))
            .body("id", not(hasItem(partyCampaignXId)));
    }

    @Test
    @Order(13)
    @TestSecurity(user = "player-a")
    void playerACreatesPartyCampaignHierarchy() {
        String body = "{\"name\":\"House Sprint\",\"goals\":[{\"name\":\"Deep clean kitchen\",\"description\":\"Shared "
            + "by the whole party\"},{\"name\":\"Water the plants\",\"description\":\"\"}]}";
        var response = given()
                           .contentType("application/json")
                           .body(body)
                           .when()
                           .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/missions")
                           .then()
                           .statusCode(201)
                           .body("id", is(partyCampaignXId))
                           .body("missions", hasSize(1))
                           .body("missions[0].name", is("House Sprint"))
                           .body("missions[0].goals", hasSize(2))
                           .body("missions[0].goals[0].name", is("Deep clean kitchen"))
                           .body("missions[0].goals[0].occurrences[0].status", is("PENDING"))
                           .body("missions[0].goals[1].occurrences[0].status", is("PENDING"));
        partyMissionId = response.extract().path("missions[0].id");
        partyGoal1Id = response.extract().path("missions[0].goals[0].id");
        partyOccurrence1Id = response.extract().path("missions[0].goals[0].occurrences[0].id");
        partyGoal2Id = response.extract().path("missions[0].goals[1].id");
        partyOccurrence2Id = response.extract().path("missions[0].goals[1].occurrences[0].id");

        given()
            .contentType("application/json")
            .body("{\"name\":\"   \",\"goals\":[{\"name\":\"x\"}]}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/missions")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_MISSION_REQUEST"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"Empty\",\"goals\":[]}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/missions")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_MISSION_REQUEST"));
    }

    @Test
    @Order(14)
    @TestSecurity(user = "player-b")
    void partyMemberSeesSameSharedOccurrences() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId)
            .then()
            .statusCode(200)
            .body("missions[0].id", is(partyMissionId))
            .body("missions[0].goals[0].id", is(partyGoal1Id))
            .body("missions[0].goals[0].occurrences[0].id", is(partyOccurrence1Id))
            .body("missions[0].goals[0].occurrences[0].status", is("PENDING"))
            .body("missions[0].goals[1].occurrences[0].id", is(partyOccurrence2Id));
        given().when().get("/api/v1/me/journey").then().statusCode(200).body("occurrences", empty());
    }

    @Test
    @Order(15)
    @TestSecurity(user = "player-a")
    void completingPartyOccurrenceHasNoEconomyEffect() {
        int balanceBefore =
            given()
                .when()
                .get("/api/v1/me/wallet")
                .then()
                .extract()
                .path("balances.find { it.currencyId == 'healthy-lifestyle::currency::healthy-coin' }.balance");
        int ledgerBefore = given().when().get("/api/v1/me/wallet").then().extract().path("ledgerEntryCount");

        given()
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/occurrences/"
                + partyOccurrence1Id + "/complete")
            .then()
            .statusCode(200)
            .body("missions[0].goals[0].occurrences[0].status", is("COMPLETED"));
        given()
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/occurrences/"
                + partyOccurrence1Id + "/complete")
            .then()
            .statusCode(200)
            .body("missions[0].goals[0].occurrences[0].status", is("COMPLETED"));

        int balanceAfter =
            given()
                .when()
                .get("/api/v1/me/wallet")
                .then()
                .extract()
                .path("balances.find { it.currencyId == 'healthy-lifestyle::currency::healthy-coin' }.balance");
        int ledgerAfter = given().when().get("/api/v1/me/wallet").then().extract().path("ledgerEntryCount");
        org.junit.jupiter.api.Assertions.assertEquals(balanceBefore, balanceAfter);
        org.junit.jupiter.api.Assertions.assertEquals(ledgerBefore, ledgerAfter);
    }

    @Test
    @Order(16)
    @TestSecurity(user = "player-b")
    void partyMemberSeesSharedCompletionWithoutPersonalState() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId)
            .then()
            .statusCode(200)
            .body("missions[0].goals[0].occurrences[0].status", is("COMPLETED"))
            .body("missions[0].goals[1].occurrences[0].status", is("PENDING"));
        given().when().get("/api/v1/me/wallet").then().statusCode(200).body("ledgerEntryCount", is(0));
        given().when().get("/api/v1/me/journey").then().statusCode(200).body("occurrences", empty());
    }

    @Test
    @Order(17)
    @TestSecurity(user = "player-b")
    void anyMemberMayCompleteAPendingPartyOccurrence() {
        int ledgerBefore = given().when().get("/api/v1/me/wallet").then().extract().path("ledgerEntryCount");
        given()
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/occurrences/"
                + partyOccurrence2Id + "/complete")
            .then()
            .statusCode(200)
            .body("missions[0].goals[1].occurrences[0].status", is("COMPLETED"));
        int ledgerAfter = given().when().get("/api/v1/me/wallet").then().extract().path("ledgerEntryCount");
        org.junit.jupiter.api.Assertions.assertEquals(ledgerBefore, ledgerAfter);
    }

    @Test
    @Order(18)
    @TestSecurity(user = "player-c")
    void nonMemberCannotReadOrMutatePartyHierarchy() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId)
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
        given()
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/occurrences/"
                + partyOccurrence1Id + "/complete")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"M\",\"goals\":[{\"name\":\"x\"}]}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId + "/missions")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
    }

    @Test
    @Order(19)
    @TestSecurity(user = "player-a")
    void creatorSeesMemberCompletionSharedBack() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyCampaignXId)
            .then()
            .statusCode(200)
            .body("missions[0].goals[0].occurrences[0].status", is("COMPLETED"))
            .body("missions[0].goals[1].occurrences[0].status", is("COMPLETED"));
    }

    @Test
    @Order(20)
    @TestSecurity(user = "player-a")
    void partyHasItsOwnWalletStoreAndRewardedGoals() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances", hasSize(1))
            .body("balances[0].currencyId", is("party::currency::party-coin"))
            .body("balances[0].balance", is(0))
            .body("ledgerEntryCount", is(0));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/stores")
            .then()
            .statusCode(200)
            .body("stores", hasSize(1))
            .body("stores[0].id", is("party::store::party-store"))
            .body("storeItems.find { it.id == 'party::store-item::party-snack' }.price.amount", is(3))
            .body("storeItems.find { it.id == 'party::store-item::party-banner' }.price.amount", is(5))
            .body("storeItems.find { it.id == 'party::store-item::party-feast' }.price.amount", is(10));

        partyEconomyCampaignId = given()
                                     .contentType("application/json")
                                     .body("{\"name\":\"Party Economy Sprint\"}")
                                     .when()
                                     .post("/api/v1/parties/" + partyP1Id + "/campaigns")
                                     .then()
                                     .statusCode(201)
                                     .extract()
                                     .path("id");

        var response = given()
                           .contentType("application/json")
                           .body("{\"name\":\"Coop chores\",\"goals\":[{\"name\":\"Team "
                               + "clean\",\"description\":\"\",\"rewardAmount\":5}]}")
                           .when()
                           .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyEconomyCampaignId + "/missions")
                           .then()
                           .statusCode(201)
                           .body("missions[0].goals[0].rewardAmount", is(5))
                           .body("missions[0].goals[0].occurrences[0].status", is("PENDING"));
        partyEconomyOccurrenceId = response.extract().path("missions[0].goals[0].occurrences[0].id");

        given()
            .contentType("application/json")
            .body("{\"name\":\"Invalid reward\",\"goals\":[{\"name\":\"x\",\"rewardAmount\":-1}]}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyEconomyCampaignId + "/missions")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_MISSION_REQUEST"));
    }

    @Test
    @Order(21)
    @TestSecurity(user = "player-a")
    void partyGoalCompletionCreditsThePartyAndNeverTheCompletingMember() {
        int personalLedgerBefore =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");

        given()
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyEconomyCampaignId + "/occurrences/"
                + partyEconomyOccurrenceId + "/complete")
            .then()
            .statusCode(200)
            .body("missions[0].goals[0].occurrences[0].status", is("COMPLETED"));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(5))
            .body("ledgerEntryCount", is(1));

        given()
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyEconomyCampaignId + "/occurrences/"
                + partyEconomyOccurrenceId + "/complete")
            .then()
            .statusCode(200)
            .body("missions[0].goals[0].occurrences[0].status", is("COMPLETED"));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(5))
            .body("ledgerEntryCount", is(1));

        given()
            .when()
            .get("/api/v1/me/wallet")
            .then()
            .statusCode(200)
            .body("ledgerEntryCount", is(personalLedgerBefore))
            .body("balances.find { it.currencyId == 'party::currency::party-coin' }", nullValue());
    }

    @Test
    @Order(22)
    @TestSecurity(user = "player-b")
    void anotherMemberSeesAndSpendsTheSharedPartyWallet() {
        String playerBId = given().when().get("/api/v1/me").then().statusCode(200).extract().path("id");
        int personalLedgerBefore =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");

        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(5))
            .body("ledgerEntryCount", is(1));

        String purchaseRequest =
            "{\"storeItemId\":\"party::store-item::party-snack\",\"requestId\":\"party-snack-b-1\"}";
        given()
            .contentType("application/json")
            .body(purchaseRequest)
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/stores/party::store::party-store/purchases")
            .then()
            .statusCode(200)
            .body("purchase.storeItemId", is("party::store-item::party-snack"))
            .body("purchase.price.amount", is(3))
            .body("purchase.playerId", is(playerBId))
            .body("wallet.balances[0].balance", is(2))
            .body("wallet.ledgerEntryCount", is(2));
        given()
            .contentType("application/json")
            .body(purchaseRequest)
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/stores/party::store::party-store/purchases")
            .then()
            .statusCode(200)
            .body("purchase.requestId", is("party-snack-b-1"))
            .body("wallet.balances[0].balance", is(2))
            .body("wallet.ledgerEntryCount", is(2));

        given()
            .when()
            .get("/api/v1/me/wallet")
            .then()
            .statusCode(200)
            .body("ledgerEntryCount", is(personalLedgerBefore))
            .body("balances.find { it.currencyId == 'party::currency::party-coin' }", nullValue());
        given().when().get("/api/v1/me/purchases").then().statusCode(200).body("size()", is(0));
    }

    @Test
    @Order(23)
    @TestSecurity(user = "player-a")
    void everyMemberReadsTheSamePartyWalletProjection() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(2))
            .body("ledgerEntryCount", is(2));
        given()
            .when()
            .get("/api/v1/me/purchases")
            .then()
            .statusCode(200)
            .body("requestId", not(hasItem("party-snack-b-1")));
    }

    @Test
    @Order(24)
    @TestSecurity(user = "player-c")
    void nonMemberCannotReadOrSpendPartyEconomy() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/stores")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
        given()
            .contentType("application/json")
            .body("{\"storeItemId\":\"party::store-item::party-snack\",\"requestId\":\"party-snack-c-1\"}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/stores/party::store::party-store/purchases")
            .then()
            .statusCode(404)
            .body("code", is("PARTY_NOT_FOUND"));
        given()
            .when()
            .get("/api/v1/parties/" + partyP2Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(0))
            .body("ledgerEntryCount", is(0));
    }

    @Test
    @Order(25)
    @TestSecurity(user = "player-a")
    void partyPurchasesRejectInsufficientFundsAndSerializeConcurrentSpending() throws Exception {
        var mission = given()
                          .contentType("application/json")
                          .body("{\"name\":\"More coop\",\"goals\":[{\"name\":\"Second team "
                              + "clean\",\"description\":\"\",\"rewardAmount\":5}]}")
                          .when()
                          .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyEconomyCampaignId + "/missions")
                          .then()
                          .statusCode(201)
                          .extract();
        String occurrenceId = mission.path("missions.find { it.name == 'More coop' }.goals[0].occurrences[0].id");
        given()
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/campaigns/" + partyEconomyCampaignId + "/occurrences/"
                + occurrenceId + "/complete")
            .then()
            .statusCode(200);
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(7))
            .body("ledgerEntryCount", is(3));

        given()
            .contentType("application/json")
            .body("{\"storeItemId\":\"party::store-item::party-feast\",\"requestId\":\"party-feast-a-1\"}")
            .when()
            .post("/api/v1/parties/" + partyP1Id + "/stores/party::store::party-store/purchases")
            .then()
            .statusCode(409)
            .body("code", is("INSUFFICIENT_FUNDS"));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(7))
            .body("ledgerEntryCount", is(3));

        var executor = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> firstPurchase = ()
                -> given()
                       .contentType("application/json")
                       .body("{\"storeItemId\":\"party::store-item::party-banner\",\"requestId\":\"concurrent-party-"
                           + "banner-a\"}")
                       .when()
                       .post("/api/v1/parties/" + partyP1Id + "/stores/party::store::party-store/purchases")
                       .statusCode();
            Callable<Integer> secondPurchase = ()
                -> given()
                       .contentType("application/json")
                       .body("{\"storeItemId\":\"party::store-item::party-banner\",\"requestId\":\"concurrent-party-"
                           + "banner-b\"}")
                       .when()
                       .post("/api/v1/parties/" + partyP1Id + "/stores/party::store::party-store/purchases")
                       .statusCode();
            var statuses = executor.invokeAll(java.util.List.of(firstPurchase, secondPurchase))
                               .stream()
                               .map(future -> {
                                   try {
                                       return future.get();
                                   } catch (Exception exception) {
                                       throw new RuntimeException(exception);
                                   }
                               })
                               .sorted()
                               .toList();
            org.junit.jupiter.api.Assertions.assertEquals(java.util.List.of(200, 409), statuses);
        } finally {
            executor.shutdownNow();
        }
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(2))
            .body("ledgerEntryCount", is(4));
    }

    @Test
    @Order(26)
    @TestSecurity(user = "player-b")
    void partyEconomyStaysOutOfEveryMemberPersonalEconomy() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(2))
            .body("ledgerEntryCount", is(4));
        given()
            .when()
            .get("/api/v1/me/wallet")
            .then()
            .statusCode(200)
            .body("ledgerEntryCount", is(0))
            .body("balances.find { it.currencyId == 'party::currency::party-coin' }", nullValue());
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/stores")
            .then()
            .statusCode(200)
            .body("stores[0].id", is("party::store::party-store"));
    }

    @Test
    @Order(27)
    @TestSecurity(user = "player-a")
    void playerCreatesAChallengeRunAndInvalidConfigurationIsRejected() {
        challengeId = given()
                          .contentType("application/json")
                          .body("{\"name\":\"No pizza\"}")
                          .when()
                          .post("/api/v1/challenges")
                          .then()
                          .statusCode(201)
                          .body("name", is("No pizza"))
                          .body("currentRunSeconds", allOf(greaterThanOrEqualTo(0), lessThan(5)))
                          .body("highScoreSeconds", is(0))
                          .body("highScoreBeaten", is(false))
                          .body("checkpointSeconds", nullValue())
                          .body("checkpointRewardXp", is(0))
                          .body("checkpointReached", is(false))
                          .body("checkpointAwarded", is(false))
                          .extract()
                          .path("id");

        given().when().get("/api/v1/me/challenges").then().statusCode(200).body("id", hasItem(challengeId));

        given()
            .contentType("application/json")
            .body("{\"name\":\"   \"}")
            .when()
            .post("/api/v1/challenges")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_CHALLENGE_REQUEST"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"Bad\",\"checkpointSeconds\":-5}")
            .when()
            .post("/api/v1/challenges")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_CHALLENGE_REQUEST"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"Bad\",\"checkpointSeconds\":0}")
            .when()
            .post("/api/v1/challenges")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_CHALLENGE_REQUEST"));
        given()
            .contentType("application/json")
            .body("{\"name\":\"Bad\",\"checkpointRewardXp\":100}")
            .when()
            .post("/api/v1/challenges")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_CHALLENGE_REQUEST"));
    }

    @Test
    @Order(28)
    @TestSecurity(user = "player-a")
    void currentRunIsDerivedFromThePersistedStartAndBreakingStartsANewRun() {
        ageChallengeRun(challengeId, java.time.Duration.ofDays(40));

        long currentRunSeconds = longPath(given().when().get("/api/v1/me/challenges").then().statusCode(200).extract(),
            "find { it.id == '" + challengeId + "' }.currentRunSeconds");
        org.junit.jupiter.api.Assertions.assertTrue(currentRunSeconds >= 3_456_000 && currentRunSeconds < 3_456_120);
        given()
            .when()
            .get("/api/v1/me/challenges")
            .then()
            .statusCode(200)
            .body("find { it.id == '" + challengeId + "' }.highScoreSeconds", is(0))
            .body("find { it.id == '" + challengeId + "' }.highScoreBeaten", is(true));

        var breakResponse = given()
                                .when()
                                .post("/api/v1/challenges/" + challengeId + "/break")
                                .then()
                                .statusCode(200)
                                .body("newHighScore", is(true))
                                .body("checkpointAwardedXp", is(0))
                                .body("challenge.currentRunSeconds", lessThan(60))
                                .body("challenge.highScoreBeaten", is(false))
                                .extract();
        long endedRunSeconds = longPath(breakResponse, "endedRunSeconds");
        challengeHighScoreSeconds = longPath(breakResponse, "challenge.highScoreSeconds");
        org.junit.jupiter.api.Assertions.assertTrue(endedRunSeconds >= 3_456_000 && endedRunSeconds < 3_456_120);
        org.junit.jupiter.api.Assertions.assertEquals(endedRunSeconds, challengeHighScoreSeconds);

        given()
            .when()
            .post("/api/v1/challenges/" + challengeId + "/break")
            .then()
            .statusCode(200)
            .body("newHighScore", is(false));
        long highScoreAfterSecondBreak =
            longPath(given().when().get("/api/v1/me/challenges").then().statusCode(200).extract(),
                "find { it.id == '" + challengeId + "' }.highScoreSeconds");
        org.junit.jupiter.api.Assertions.assertEquals(challengeHighScoreSeconds, highScoreAfterSecondBreak);
    }

    @Test
    @Order(29)
    @TestSecurity(user = "player-a")
    void checkpointIsConfiguredFromTheHighScoreWithoutBecomingProgressState() {
        given()
            .when()
            .post("/api/v1/challenges/" + challengeId + "/checkpoint/claim")
            .then()
            .statusCode(409)
            .body("code", is("CHALLENGE_CHECKPOINT_NOT_CONFIGURED"));

        given()
            .contentType("application/json")
            .body("{\"checkpointSeconds\":" + challengeHighScoreSeconds + ",\"checkpointRewardXp\":100}")
            .when()
            .put("/api/v1/challenges/" + challengeId + "/checkpoint")
            .then()
            .statusCode(200)
            .body("checkpointSeconds", is((int) challengeHighScoreSeconds))
            .body("checkpointRewardXp", is(100))
            .body("checkpointReached", is(false))
            .body("checkpointAwarded", is(false));

        given()
            .when()
            .post("/api/v1/challenges/" + challengeId + "/checkpoint/claim")
            .then()
            .statusCode(409)
            .body("code", is("CHALLENGE_CHECKPOINT_NOT_REACHED"));

        given()
            .contentType("application/json")
            .body("{\"checkpointSeconds\":null,\"checkpointRewardXp\":100}")
            .when()
            .put("/api/v1/challenges/" + challengeId + "/checkpoint")
            .then()
            .statusCode(400)
            .body("code", is("INVALID_CHALLENGE_REQUEST"));
        given()
            .contentType("application/json")
            .body("{\"checkpointSeconds\":null,\"checkpointRewardXp\":0}")
            .when()
            .put("/api/v1/challenges/" + challengeId + "/checkpoint")
            .then()
            .statusCode(200)
            .body("checkpointSeconds", nullValue())
            .body("checkpointRewardXp", is(0));
        given()
            .contentType("application/json")
            .body("{\"checkpointSeconds\":" + challengeHighScoreSeconds + ",\"checkpointRewardXp\":100}")
            .when()
            .put("/api/v1/challenges/" + challengeId + "/checkpoint")
            .then()
            .statusCode(200)
            .body("checkpointRewardXp", is(100));
    }

    @Test
    @Order(30)
    @TestSecurity(user = "player-a")
    void checkpointRewardIsPaidExactlyOncePerRunThroughThePersonalLedger() {
        int xpBefore = given()
                           .when()
                           .get("/api/v1/me/wallet")
                           .then()
                           .statusCode(200)
                           .extract()
                           .path("balances.find { it.currencyId == 'tlom::currency::xp' }.balance");
        int ledgerBefore =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");

        ageChallengeRun(challengeId, java.time.Duration.ofSeconds(challengeHighScoreSeconds + 3600));

        var claim = given()
                        .when()
                        .post("/api/v1/challenges/" + challengeId + "/checkpoint/claim")
                        .then()
                        .statusCode(200)
                        .body("awarded", is(true))
                        .body("rewardXp", is(100))
                        .body("challenge.checkpointReached", is(true))
                        .body("challenge.checkpointAwarded", is(true))
                        .body("challenge.highScoreBeaten", is(true))
                        .extract();
        long runStillRunning = longPath(claim, "challenge.currentRunSeconds");
        org.junit.jupiter.api.Assertions.assertTrue(runStillRunning >= challengeHighScoreSeconds + 3600);

        int xpAfterClaim = given()
                               .when()
                               .get("/api/v1/me/wallet")
                               .then()
                               .statusCode(200)
                               .extract()
                               .path("balances.find { it.currencyId == 'tlom::currency::xp' }.balance");
        int ledgerAfterClaim =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");
        org.junit.jupiter.api.Assertions.assertEquals(xpBefore + 100, xpAfterClaim);
        org.junit.jupiter.api.Assertions.assertEquals(ledgerBefore + 1, ledgerAfterClaim);

        given()
            .when()
            .post("/api/v1/challenges/" + challengeId + "/checkpoint/claim")
            .then()
            .statusCode(200)
            .body("awarded", is(false))
            .body("rewardXp", is(0));
        int xpAfterRepeat = given()
                                .when()
                                .get("/api/v1/me/wallet")
                                .then()
                                .statusCode(200)
                                .extract()
                                .path("balances.find { it.currencyId == 'tlom::currency::xp' }.balance");
        int ledgerAfterRepeat =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");
        org.junit.jupiter.api.Assertions.assertEquals(xpAfterClaim, xpAfterRepeat);
        org.junit.jupiter.api.Assertions.assertEquals(ledgerAfterClaim, ledgerAfterRepeat);
    }

    @Test
    @Order(31)
    @TestSecurity(user = "player-a")
    void breakingAfterACheckpointDoesNotDuplicateTheRewardAndTheNextRunCanEarnItAgain() {
        int xpBefore = given()
                           .when()
                           .get("/api/v1/me/wallet")
                           .then()
                           .statusCode(200)
                           .extract()
                           .path("balances.find { it.currencyId == 'tlom::currency::xp' }.balance");
        int ledgerBefore =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");

        var breakResponse = given()
                                .when()
                                .post("/api/v1/challenges/" + challengeId + "/break")
                                .then()
                                .statusCode(200)
                                .body("newHighScore", is(true))
                                .body("checkpointAwardedXp", is(0))
                                .extract();
        long newHighScore = longPath(breakResponse, "challenge.highScoreSeconds");
        org.junit.jupiter.api.Assertions.assertTrue(newHighScore >= challengeHighScoreSeconds + 3600);

        int xpAfterBreak = given()
                               .when()
                               .get("/api/v1/me/wallet")
                               .then()
                               .statusCode(200)
                               .extract()
                               .path("balances.find { it.currencyId == 'tlom::currency::xp' }.balance");
        int ledgerAfterBreak =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");
        org.junit.jupiter.api.Assertions.assertEquals(xpBefore, xpAfterBreak);
        org.junit.jupiter.api.Assertions.assertEquals(ledgerBefore, ledgerAfterBreak);

        ageChallengeRun(challengeId, java.time.Duration.ofSeconds(challengeHighScoreSeconds + 60));
        given()
            .when()
            .post("/api/v1/challenges/" + challengeId + "/checkpoint/claim")
            .then()
            .statusCode(200)
            .body("awarded", is(true))
            .body("rewardXp", is(100));
        int xpAfterNewRun = given()
                                .when()
                                .get("/api/v1/me/wallet")
                                .then()
                                .statusCode(200)
                                .extract()
                                .path("balances.find { it.currencyId == 'tlom::currency::xp' }.balance");
        org.junit.jupiter.api.Assertions.assertEquals(xpBefore + 100, xpAfterNewRun);
    }

    @Test
    @Order(32)
    @TestSecurity(user = "player-c")
    void challengeRunsArePlayerScopedAndNeverTouchPartyEconomy() {
        given().when().get("/api/v1/me/challenges").then().statusCode(200).body("size()", is(0));
        given()
            .when()
            .post("/api/v1/challenges/" + challengeId + "/break")
            .then()
            .statusCode(404)
            .body("code", is("CHALLENGE_NOT_FOUND"));
        given()
            .when()
            .post("/api/v1/challenges/" + challengeId + "/checkpoint/claim")
            .then()
            .statusCode(404)
            .body("code", is("CHALLENGE_NOT_FOUND"));
        given()
            .contentType("application/json")
            .body("{\"checkpointSeconds\":3600,\"checkpointRewardXp\":100}")
            .when()
            .put("/api/v1/challenges/" + challengeId + "/checkpoint")
            .then()
            .statusCode(404)
            .body("code", is("CHALLENGE_NOT_FOUND"));
        given()
            .when()
            .get("/api/v1/me/wallet")
            .then()
            .statusCode(200)
            .body("ledgerEntryCount", is(0))
            .body("balances.find { it.currencyId == 'tlom::currency::xp' }.balance", is(0));
        given()
            .when()
            .get("/api/v1/parties/" + partyP2Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(0))
            .body("ledgerEntryCount", is(0));
    }

    @Test
    @Order(33)
    @TestSecurity(user = "player-a")
    void challengeRewardsStayOutOfThePartyWallet() {
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(2))
            .body("ledgerEntryCount", is(4));
        given()
            .when()
            .get("/api/v1/me/challenges")
            .then()
            .statusCode(200)
            .body("find { it.id == '" + challengeId + "' }.checkpointAwarded", is(true));
    }

    @Test
    @Order(34)
    @TestSecurity(user = "player-a")
    void uninstallRemovesPackageContentButKeepsLedgerAndPurchaseHistory() {
        int xpBefore = given()
                           .when()
                           .get("/api/v1/me/wallet")
                           .then()
                           .statusCode(200)
                           .extract()
                           .path("balances.find { it.currencyId == 'tlom::currency::xp' }.balance");
        int ledgerBefore =
            given().when().get("/api/v1/me/wallet").then().statusCode(200).extract().path("ledgerEntryCount");
        int purchasesBefore =
            given().when().get("/api/v1/me/purchases").then().statusCode(200).extract().path("size()");

        given().when().delete("/api/v1/packages/healthy-lifestyle").then().statusCode(204);

        given()
            .when()
            .get("/api/v1/me/journey")
            .then()
            .statusCode(200)
            .body("installations.packageId", not(hasItem("healthy-lifestyle")))
            .body("installations.packageId", hasItem("study-focus"))
            .body("occurrences.findAll { it.goalId.startsWith('healthy-lifestyle::') }.size()", is(0));
        given()
            .when()
            .get("/api/v1/me/stores")
            .then()
            .statusCode(200)
            .body("stores.id", not(hasItem("healthy-lifestyle::store::healthy-store")))
            .body("stores.id", hasItem("study-focus::store::study-rewards"));
        given()
            .when()
            .get("/api/v1/me/wallet")
            .then()
            .statusCode(200)
            .body("ledgerEntryCount", is(ledgerBefore))
            .body("balances.find { it.currencyId == 'tlom::currency::xp' }.balance", is(xpBefore));
        given().when().get("/api/v1/me/purchases").then().statusCode(200).body("size()", is(purchasesBefore));

        given()
            .when()
            .post("/api/v1/goal-occurrences/" + playerAOccurrenceId + "/complete")
            .then()
            .statusCode(404)
            .body("code", is("GOAL_OCCURRENCE_NOT_FOUND"));
        given()
            .when()
            .delete("/api/v1/packages/healthy-lifestyle")
            .then()
            .statusCode(404)
            .body("code", is("PACKAGE_NOT_INSTALLED"));
        given()
            .when()
            .delete("/api/v1/packages/unknown-package")
            .then()
            .statusCode(404)
            .body("code", is("PACKAGE_NOT_FOUND"));

        given()
            .contentType("application/json")
            .body("{\"values\":{}}")
            .when()
            .post("/api/v1/packages/healthy-lifestyle/install")
            .then()
            .statusCode(201);
        given()
            .when()
            .get("/api/v1/me/journey")
            .then()
            .statusCode(200)
            .body("installations.packageId", hasItem("healthy-lifestyle"))
            .body("occurrences.find { it.id == '" + playerAOccurrenceId + "' }.status", is("PENDING"));
        // A reinstall recreates the same occurrence id, so the old ledger source keys keep the rewards idempotent.
        given()
            .when()
            .post("/api/v1/goal-occurrences/" + playerAOccurrenceId + "/complete")
            .then()
            .statusCode(200)
            .body("wallet.ledgerEntryCount", is(ledgerBefore))
            .body("wallet.balances.find { it.currencyId == 'tlom::currency::xp' }.balance", is(xpBefore));
    }

    @Test
    @Order(35)
    @TestSecurity(user = "player-b")
    void uninstallingAnotherPlayersPackageIsImpossible() {
        given().when().get("/api/v1/me/journey").then().statusCode(200).body("installations", empty());
        given()
            .when()
            .delete("/api/v1/packages/healthy-lifestyle")
            .then()
            .statusCode(404)
            .body("code", is("PACKAGE_NOT_INSTALLED"));
        given().when().get("/api/v1/me/journey").then().statusCode(200).body("installations", empty());
    }

    @Test
    @Order(36)
    @TestSecurity(user = "player-a")
    void resettingTheAccountWipesProgressButKeepsIdentityAndSharedParties() {
        String soloPartyId = given()
                                 .contentType("application/json")
                                 .body("{\"name\":\"Solo Party\"}")
                                 .when()
                                 .post("/api/v1/parties")
                                 .then()
                                 .statusCode(201)
                                 .extract()
                                 .path("id");

        given().when().delete("/api/v1/me").then().statusCode(204);

        given().when().get("/api/v1/me").then().statusCode(200).body("id", is(playerAId));
        given()
            .when()
            .get("/api/v1/me/journey")
            .then()
            .statusCode(200)
            .body("installations", empty())
            .body("occurrences", empty());
        given().when().get("/api/v1/me/wallet").then().statusCode(200).body("ledgerEntryCount", is(0));
        given().when().get("/api/v1/me/purchases").then().statusCode(200).body("size()", is(0));
        given().when().get("/api/v1/me/challenges").then().statusCode(200).body("size()", is(0));
        given()
            .when()
            .get("/api/v1/me/parties")
            .then()
            .statusCode(200)
            .body("id", not(hasItem(soloPartyId)))
            .body("id", not(hasItems(partyP1Id, partyP2Id)));
        given().when().get("/api/v1/parties/" + partyP1Id).then().statusCode(404).body("code", is("PARTY_NOT_FOUND"));
        given().when().get("/api/v1/parties/" + soloPartyId).then().statusCode(404).body("code", is("PARTY_NOT_FOUND"));
    }

    @Test
    @Order(37)
    @TestSecurity(user = "player-b")
    void partiesWithOtherMembersSurviveTheResetOfTheirCreator() {
        given().when().get("/api/v1/me/parties").then().statusCode(200).body("id", hasItem(partyP1Id));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id)
            .then()
            .statusCode(200)
            .body("members", hasSize(2))
            .body("members.playerId", not(hasItem(playerAId)));
        given()
            .when()
            .get("/api/v1/parties/" + partyP1Id + "/wallet")
            .then()
            .statusCode(200)
            .body("balances[0].balance", is(2))
            .body("ledgerEntryCount", is(4));
    }

    @Test
    @Order(38)
    @TestSecurity(user = "player-a")
    void devResetEmptiesEveryTableAndReprovisionsThePlayer() {
        given().when().post("/api/v1/dev/database/reset").then().statusCode(204);
        given().when().get("/api/v1/me").then().statusCode(200).body("id", is(playerAId));
        given()
            .when()
            .get("/api/v1/me/journey")
            .then()
            .statusCode(200)
            .body("installations", empty())
            .body("occurrences", empty());
        given().when().get("/api/v1/me/wallet").then().statusCode(200).body("ledgerEntryCount", is(0));
        given().when().get("/api/v1/me/parties").then().statusCode(200).body("size()", is(0));
        given().when().get("/api/v1/me/challenges").then().statusCode(200).body("size()", is(0));
    }

    @Test
    @Order(39)
    @TestSecurity(user = "player-b")
    void devResetAlsoWipedTheOtherPlayers() {
        given().when().get("/api/v1/me/parties").then().statusCode(200).body("size()", is(0));
        given().when().get("/api/v1/me/wallet").then().statusCode(200).body("ledgerEntryCount", is(0));
    }

    private static long longPath(
        io.restassured.response.ExtractableResponse<io.restassured.response.Response> response, String expression) {
        Number value = response.path(expression);
        return value.longValue();
    }

    private void ageChallengeRun(String challengeId, java.time.Duration age) {
        io.quarkus.narayana.jta.QuarkusTransaction.requiringNew().run(
            ()
                -> entityManager.createNativeQuery("update challenge_run set started_at = :startedAt where id = :id")
                    .setParameter("startedAt", java.time.Instant.now().minus(age).toString())
                    .setParameter("id", challengeId)
                    .executeUpdate());
    }
}
