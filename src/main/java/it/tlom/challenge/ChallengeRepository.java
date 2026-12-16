package it.tlom.challenge;

import java.util.List;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;

@ApplicationScoped
public class ChallengeRepository {
    @PersistenceContext EntityManager entityManager;

    public void add(ChallengeRun run) {
        entityManager.persist(new ChallengeRunEntity(run));
    }

    public ChallengeRun findByIdForPlayer(String id, String playerId, boolean lock) {
        var entity =
            entityManager.find(ChallengeRunEntity.class, id, lock ? LockModeType.PESSIMISTIC_WRITE : LockModeType.NONE);
        return entity == null || !entity.playerId.equals(playerId) ? null : entity.toModel();
    }

    public List<ChallengeRun> findByPlayerId(String playerId) {
        return entityManager
            .createQuery(
                "from ChallengeRunEntity where playerId = :playerId order by createdAt, id", ChallengeRunEntity.class)
            .setParameter("playerId", playerId)
            .getResultList()
            .stream()
            .map(ChallengeRunEntity::toModel)
            .toList();
    }

    public void restart(String id, String startedAt, long highScoreSeconds) {
        var entity = entityManager.find(ChallengeRunEntity.class, id);
        entity.startedAt = startedAt;
        entity.highScoreSeconds = highScoreSeconds;
    }

    public void configureCheckpoint(String id, Long checkpointSeconds, int checkpointRewardXp) {
        var entity = entityManager.find(ChallengeRunEntity.class, id);
        entity.checkpointSeconds = checkpointSeconds;
        entity.checkpointRewardXp = checkpointRewardXp;
    }
}
