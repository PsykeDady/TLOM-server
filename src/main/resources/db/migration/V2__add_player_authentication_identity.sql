ALTER TABLE players ADD COLUMN auth_issuer VARCHAR(512);
ALTER TABLE players ADD COLUMN auth_subject VARCHAR(512);

UPDATE players
SET auth_issuer = 'http://localhost:8180/realms/tlom',
    auth_subject = 'player-psyke'
WHERE id = 'player-psyke';

ALTER TABLE players ALTER COLUMN auth_issuer SET NOT NULL;
ALTER TABLE players ALTER COLUMN auth_subject SET NOT NULL;

ALTER TABLE players ADD CONSTRAINT uq_players_authentication_identity UNIQUE (auth_issuer, auth_subject);