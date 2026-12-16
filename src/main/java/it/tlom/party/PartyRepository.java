package it.tlom.party;

import java.util.List;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

@ApplicationScoped
public class PartyRepository {
    @PersistenceContext EntityManager entityManager;

    public void addParty(Party party) {
        entityManager.persist(new PartyEntity(party));
    }

    public void addMembership(String partyId, String playerId, String joinedAt) {
        entityManager.persist(
            new PartyMembershipEntity(partyId + "::member::" + playerId, partyId, playerId, joinedAt));
    }

    public void addMembershipIfMissing(String partyId, String playerId, String joinedAt) {
        entityManager.createNativeQuery("""
                insert into party_membership (id, party_id, player_id, joined_at)
                values (?, ?, ?, ?)
                on conflict do nothing
                """)
            .setParameter(1, partyId + "::member::" + playerId)
            .setParameter(2, partyId)
            .setParameter(3, playerId)
            .setParameter(4, joinedAt)
            .executeUpdate();
    }

    public Party findById(String id) {
        var entity = entityManager.find(PartyEntity.class, id);
        return entity == null ? null : entity.toModel();
    }

    public Party findByJoinCode(String joinCode) {
        return entityManager.createQuery("from PartyEntity where joinCode = :joinCode", PartyEntity.class)
            .setParameter("joinCode", joinCode)
            .getResultStream()
            .findFirst()
            .map(PartyEntity::toModel)
            .orElse(null);
    }

    public List<Party> findByPlayerId(String playerId) {
        return entityManager
            .createQuery(
                "select party from PartyEntity party, PartyMembershipEntity membership where membership.partyId = "
                    + "party.id and membership.playerId = :playerId order by party.createdAt, party.id",
                PartyEntity.class)
            .setParameter("playerId", playerId)
            .getResultList()
            .stream()
            .map(PartyEntity::toModel)
            .toList();
    }

    public boolean isMember(String partyId, String playerId) {
        return entityManager
                   .createQuery("select count(membership) from PartyMembershipEntity membership where "
                           + "membership.partyId = :partyId and membership.playerId = :playerId",
                       Long.class)
                   .setParameter("partyId", partyId)
                   .setParameter("playerId", playerId)
                   .getSingleResult()
            > 0;
    }

    public int memberCount(String partyId) {
        return entityManager
            .createQuery(
                "select count(membership) from PartyMembershipEntity membership where membership.partyId = :partyId",
                Long.class)
            .setParameter("partyId", partyId)
            .getSingleResult()
            .intValue();
    }

    public List<PartyMembership> memberships(String partyId) {
        return entityManager
            .createQuery(
                "from PartyMembershipEntity where partyId = :partyId order by joinedAt", PartyMembershipEntity.class)
            .setParameter("partyId", partyId)
            .getResultList()
            .stream()
            .map(PartyMembershipEntity::toModel)
            .toList();
    }

    public void addCampaign(PartyCampaign campaign) {
        entityManager.persist(new PartyCampaignEntity(campaign));
    }

    public PartyCampaign findCampaignById(String id) {
        var entity = entityManager.find(PartyCampaignEntity.class, id);
        return entity == null ? null : entity.toModel();
    }

    public List<PartyCampaign> findCampaignsByPartyId(String partyId) {
        return entityManager
            .createQuery(
                "from PartyCampaignEntity where partyId = :partyId order by createdAt, id", PartyCampaignEntity.class)
            .setParameter("partyId", partyId)
            .getResultList()
            .stream()
            .map(PartyCampaignEntity::toModel)
            .toList();
    }

    public void addMission(PartyMission mission) {
        entityManager.persist(new PartyMissionEntity(mission));
    }

    public void addGoal(PartyGoal goal) {
        entityManager.persist(new PartyGoalEntity(goal));
    }

    public void addOccurrence(PartyGoalOccurrence occurrence) {
        entityManager.persist(new PartyGoalOccurrenceEntity(occurrence));
    }

    public List<PartyMission> findMissionsByCampaignId(String campaignId) {
        return entityManager
            .createQuery("from PartyMissionEntity where partyCampaignId = :campaignId order by createdAt, id",
                PartyMissionEntity.class)
            .setParameter("campaignId", campaignId)
            .getResultList()
            .stream()
            .map(PartyMissionEntity::toModel)
            .toList();
    }

    public List<PartyGoal> findGoalsByCampaignId(String campaignId) {
        return entityManager
            .createQuery(
                "from PartyGoalEntity where partyCampaignId = :campaignId order by position, id", PartyGoalEntity.class)
            .setParameter("campaignId", campaignId)
            .getResultList()
            .stream()
            .map(PartyGoalEntity::toModel)
            .toList();
    }

    public List<PartyGoalOccurrence> findOccurrencesByCampaignId(String campaignId) {
        return entityManager
            .createQuery(
                "select occurrence from PartyGoalOccurrenceEntity occurrence where occurrence.partyGoalId in (select "
                    + "goal.id from PartyGoalEntity goal where goal.partyCampaignId = :campaignId) order by "
                    + "occurrence.id",
                PartyGoalOccurrenceEntity.class)
            .setParameter("campaignId", campaignId)
            .getResultList()
            .stream()
            .map(PartyGoalOccurrenceEntity::toModel)
            .toList();
    }

    public PartyGoal findGoalById(String goalId) {
        var entity = entityManager.find(PartyGoalEntity.class, goalId);
        return entity == null ? null : entity.toModel();
    }

    public PartyGoalOccurrence findOccurrence(String occurrenceId, boolean lock) {
        var entity = entityManager.find(
            PartyGoalOccurrenceEntity.class, occurrenceId, lock ? LockModeType.PESSIMISTIC_WRITE : LockModeType.NONE);
        return entity == null ? null : entity.toModel();
    }

    public void completeOccurrence(String occurrenceId) {
        entityManager.find(PartyGoalOccurrenceEntity.class, occurrenceId).status = "COMPLETED";
    }

    public void lockParty(String partyId) {
        entityManager.find(PartyEntity.class, partyId, LockModeType.PESSIMISTIC_WRITE);
    }

    public boolean hasPartyLedgerSource(String partyId, String sourceKey) {
        return entityManager
                   .createQuery("select count(entity) from PartyLedgerEntryEntity entity where entity.partyId = "
                           + ":partyId and entity.sourceKey = :sourceKey",
                       Long.class)
                   .setParameter("partyId", partyId)
                   .setParameter("sourceKey", sourceKey)
                   .getSingleResult()
            > 0;
    }

    public void addPartyLedger(String partyId, PartyLedgerState state) {
        entityManager.persist(new PartyLedgerEntryEntity(partyId, state));
    }

    public int partyWalletBalance(String partyId, String currencyId) {
        Long balance = entityManager
                           .createQuery("select coalesce(sum(entity.amount), 0) from PartyLedgerEntryEntity entity "
                                   + "where entity.partyId = :partyId and entity.currencyId = :currencyId",
                               Long.class)
                           .setParameter("partyId", partyId)
                           .setParameter("currencyId", currencyId)
                           .getSingleResult();
        return balance.intValue();
    }

    public int partyLedgerCount(String partyId) {
        return entityManager
            .createQuery(
                "select count(entity) from PartyLedgerEntryEntity entity where entity.partyId = :partyId", Long.class)
            .setParameter("partyId", partyId)
            .getSingleResult()
            .intValue();
    }

    public PartyPurchase findPartyPurchase(String partyId, String requestId) {
        return entityManager
            .createQuery("from PartyPurchaseEntity where partyId = :partyId and requestId = :requestId",
                PartyPurchaseEntity.class)
            .setParameter("partyId", partyId)
            .setParameter("requestId", requestId)
            .getResultStream()
            .findFirst()
            .map(PartyPurchaseEntity::toModel)
            .orElse(null);
    }

    public void addPartyPurchase(PartyPurchase purchase) {
        entityManager.persist(new PartyPurchaseEntity(purchase));
    }

    public record PartyLedgerState(
        String id, String currencyId, int amount, String sourceType, String sourceId, String sourceKey) {}
}
