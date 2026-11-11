ALTER TABLE party_campaign_goal ADD COLUMN reward_amount INTEGER NOT NULL DEFAULT 0;
ALTER TABLE party_campaign_goal ADD CONSTRAINT ck_party_campaign_goal_reward_amount CHECK (reward_amount >= 0);

CREATE TABLE party_ledger_entry (
    id VARCHAR(255) PRIMARY KEY,
    party_id VARCHAR(128) NOT NULL REFERENCES parties(id),
    currency_id VARCHAR(255) NOT NULL,
    amount INTEGER NOT NULL,
    source_type VARCHAR(64) NOT NULL,
    source_id VARCHAR(255) NOT NULL,
    source_key VARCHAR(512) NOT NULL,
    CONSTRAINT uq_party_ledger_entry_party_source_key UNIQUE (party_id, source_key)
);

CREATE INDEX ix_party_ledger_entry_party_currency ON party_ledger_entry (party_id, currency_id);

CREATE TABLE party_purchase (
    id VARCHAR(255) PRIMARY KEY,
    party_id VARCHAR(128) NOT NULL REFERENCES parties(id),
    player_id VARCHAR(128) NOT NULL REFERENCES players(id),
    request_id VARCHAR(255) NOT NULL,
    store_id VARCHAR(255) NOT NULL,
    store_item_id VARCHAR(255) NOT NULL,
    price_currency_id VARCHAR(255) NOT NULL,
    price_amount INTEGER NOT NULL CHECK (price_amount > 0),
    purchased_at VARCHAR(64) NOT NULL,
    CONSTRAINT uq_party_purchase_party_request_id UNIQUE (party_id, request_id)
);
