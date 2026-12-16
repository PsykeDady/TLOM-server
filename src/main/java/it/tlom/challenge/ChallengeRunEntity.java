package it.tlom.challenge;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "challenge_run")
class ChallengeRunEntity {
    @Id String id;
    @Column(name = "player_id") String playerId;
    String name;
    @Column(name = "started_at") String startedAt;
    @Column(name = "high_score_seconds") long highScoreSeconds;
    @Column(name = "checkpoint_seconds") Long checkpointSeconds;
    @Column(name = "checkpoint_reward_xp") int checkpointRewardXp;
    @Column(name = "created_at") String createdAt;
    String revision;

    protected ChallengeRunEntity() {
    }

    ChallengeRunEntity(ChallengeRun run) {
        id = run.id();
        playerId = run.playerId();
        name = run.name();
        startedAt = run.startedAt();
        highScoreSeconds = run.highScoreSeconds();
        checkpointSeconds = run.checkpointSeconds();
        checkpointRewardXp = run.checkpointRewardXp();
        createdAt = run.createdAt();
        revision = run.revision();
    }

    ChallengeRun toModel() {
        return new ChallengeRun(id, playerId, name, startedAt, highScoreSeconds, checkpointSeconds, checkpointRewardXp,
            createdAt, revision);
    }
}
