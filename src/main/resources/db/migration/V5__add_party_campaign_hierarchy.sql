CREATE TABLE party_campaign_mission (
    id VARCHAR(255) PRIMARY KEY,
    party_campaign_id VARCHAR(128) NOT NULL REFERENCES party_campaign(id),
    name VARCHAR(255) NOT NULL,
    created_at VARCHAR(64) NOT NULL
);

CREATE INDEX ix_party_campaign_mission_campaign ON party_campaign_mission (party_campaign_id);

CREATE TABLE party_campaign_goal (
    id VARCHAR(255) PRIMARY KEY,
    party_campaign_id VARCHAR(128) NOT NULL REFERENCES party_campaign(id),
    mission_id VARCHAR(255) NOT NULL REFERENCES party_campaign_mission(id),
    name VARCHAR(255) NOT NULL,
    description TEXT NOT NULL,
    position INTEGER NOT NULL,
    created_at VARCHAR(64) NOT NULL
);

CREATE INDEX ix_party_campaign_goal_campaign ON party_campaign_goal (party_campaign_id);
CREATE INDEX ix_party_campaign_goal_mission ON party_campaign_goal (mission_id);

CREATE TABLE party_goal_occurrence (
    id VARCHAR(255) PRIMARY KEY,
    party_goal_id VARCHAR(255) NOT NULL REFERENCES party_campaign_goal(id),
    status VARCHAR(32) NOT NULL,
    CONSTRAINT ck_party_goal_occurrence_status CHECK (status IN ('PENDING', 'COMPLETED', 'SKIPPED'))
);

CREATE INDEX ix_party_goal_occurrence_goal ON party_goal_occurrence (party_goal_id);
