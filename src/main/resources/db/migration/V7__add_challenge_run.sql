CREATE TABLE challenge_run (
    id VARCHAR(128) PRIMARY KEY,
    player_id VARCHAR(128) NOT NULL REFERENCES players(id),
    name VARCHAR(255) NOT NULL,
    started_at VARCHAR(64) NOT NULL,
    high_score_seconds BIGINT NOT NULL DEFAULT 0,
    checkpoint_seconds BIGINT,
    checkpoint_reward_xp INTEGER NOT NULL DEFAULT 0,
    created_at VARCHAR(64) NOT NULL,
    revision VARCHAR(64) NOT NULL,
    CONSTRAINT ck_challenge_run_high_score CHECK (high_score_seconds >= 0),
    CONSTRAINT ck_challenge_run_checkpoint CHECK (checkpoint_seconds IS NULL OR checkpoint_seconds > 0),
    CONSTRAINT ck_challenge_run_checkpoint_reward CHECK (checkpoint_reward_xp >= 0)
);

CREATE INDEX ix_challenge_run_player ON challenge_run (player_id);
