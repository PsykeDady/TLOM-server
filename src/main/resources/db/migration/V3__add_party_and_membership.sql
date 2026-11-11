CREATE TABLE parties (
    id VARCHAR(128) PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    created_by_player_id VARCHAR(128) NOT NULL REFERENCES players(id),
    created_at VARCHAR(64) NOT NULL,
    revision VARCHAR(64) NOT NULL,
    join_code VARCHAR(128) NOT NULL,
    CONSTRAINT uq_parties_join_code UNIQUE (join_code)
);

CREATE TABLE party_membership (
    id VARCHAR(255) PRIMARY KEY,
    party_id VARCHAR(128) NOT NULL REFERENCES parties(id),
    player_id VARCHAR(128) NOT NULL REFERENCES players(id),
    joined_at VARCHAR(64) NOT NULL,
    CONSTRAINT uq_party_membership_party_player UNIQUE (party_id, player_id)
);

CREATE INDEX ix_party_membership_player ON party_membership (player_id);
