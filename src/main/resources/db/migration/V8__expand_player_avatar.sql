ALTER TABLE players
    ADD COLUMN avatar_hair_style VARCHAR(128) NOT NULL DEFAULT 'hair-short',
    ADD COLUMN avatar_face_hair VARCHAR(128) NOT NULL DEFAULT 'face-clean',
    ADD COLUMN avatar_hair_color VARCHAR(128) NOT NULL DEFAULT 'hair-brown',
    ADD COLUMN avatar_skin VARCHAR(128) NOT NULL DEFAULT 'skin-medium',
    ADD COLUMN avatar_hat VARCHAR(128) NOT NULL DEFAULT 'hat-none',
    ADD COLUMN avatar_lower VARCHAR(128) NOT NULL DEFAULT 'lower-farmer',
    ADD COLUMN avatar_shoes VARCHAR(128) NOT NULL DEFAULT 'shoes-farmer',
    ADD COLUMN avatar_weapon VARCHAR(128) NOT NULL DEFAULT 'weapon-none';

ALTER TABLE players
    ALTER COLUMN avatar_hair_style DROP DEFAULT,
    ALTER COLUMN avatar_face_hair DROP DEFAULT,
    ALTER COLUMN avatar_hair_color DROP DEFAULT,
    ALTER COLUMN avatar_skin DROP DEFAULT,
    ALTER COLUMN avatar_hat DROP DEFAULT,
    ALTER COLUMN avatar_lower DROP DEFAULT,
    ALTER COLUMN avatar_shoes DROP DEFAULT,
    ALTER COLUMN avatar_weapon DROP DEFAULT;
