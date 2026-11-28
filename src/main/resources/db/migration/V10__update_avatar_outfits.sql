UPDATE players
SET avatar_top = 'top-apprentice'
WHERE avatar_body = 'body-mage' AND avatar_top = 'top-farmer';

UPDATE players
SET avatar_weapon = 'weapon-none'
WHERE avatar_weapon = 'weapon-sickle';
