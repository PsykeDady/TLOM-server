package it.tlom.player;

import java.util.List;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Deletes everything a player owns while keeping the identity row (players) intact.
 * Ledger entries are erased together with the rest of the progress: an explicit reset is the only
 * action allowed to remove them, a package uninstall never does.
 */
@ApplicationScoped
public class PlayerResetRepository {
    @PersistenceContext EntityManager entityManager;

    public void deleteProgress(String playerId) {
        List<String> soleParties =
            entityManager.createNativeQuery("""
                select p.id from parties p
                where p.created_by_player_id = :playerId
                  and (select count(*) from party_membership m where m.party_id = p.id) <= 1
                """, String.class).setParameter("playerId", playerId).getResultList();
        if (!soleParties.isEmpty())
            deleteParties(soleParties);
        // Shared parties survive: the player only leaves them, their history stays readable for the members.
        update("delete from party_membership where player_id = :playerId", playerId);
        update("delete from challenge_run where player_id = :playerId", playerId);
        update("delete from goal_occurrence where player_id = :playerId", playerId);
        update("delete from package_installation where player_id = :playerId", playerId);
        update("delete from ledger_entry where player_id = :playerId", playerId);
        update("delete from purchase where player_id = :playerId", playerId);
    }

    private void deleteParties(List<String> partyIds) {
        execute("""
                delete from party_goal_occurrence where party_goal_id in (
                    select g.id from party_campaign_goal g where g.party_campaign_id in (
                        select c.id from party_campaign c where c.party_id in (:partyIds)))
                """, partyIds);
        execute("delete from party_campaign_goal where party_campaign_id in (select id from party_campaign where "
                + "party_id in (:partyIds))",
            partyIds);
        execute("delete from party_campaign_mission where party_campaign_id in (select id from party_campaign where "
                + "party_id in (:partyIds))",
            partyIds);
        execute("delete from party_campaign where party_id in (:partyIds)", partyIds);
        execute("delete from party_purchase where party_id in (:partyIds)", partyIds);
        execute("delete from party_ledger_entry where party_id in (:partyIds)", partyIds);
        execute("delete from party_membership where party_id in (:partyIds)", partyIds);
        execute("delete from parties where id in (:partyIds)", partyIds);
    }

    private void update(String sql, String playerId) {
        entityManager.createNativeQuery(sql).setParameter("playerId", playerId).executeUpdate();
    }

    private void execute(String sql, List<String> partyIds) {
        entityManager.createNativeQuery(sql).setParameter("partyIds", partyIds).executeUpdate();
    }
}
