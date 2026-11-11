CREATE TABLE party_campaign (
    id VARCHAR(128) PRIMARY KEY,
    party_id VARCHAR(128) NOT NULL REFERENCES parties(id),
    name VARCHAR(255) NOT NULL,
    created_by_player_id VARCHAR(128) NOT NULL REFERENCES players(id),
    created_at VARCHAR(64) NOT NULL,
    revision VARCHAR(64) NOT NULL
);

CREATE INDEX ix_party_campaign_party ON party_campaign (party_id);
