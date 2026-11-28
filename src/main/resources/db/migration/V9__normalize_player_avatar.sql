UPDATE players
SET avatar_body = CASE WHEN avatar_body IN ('body-default') THEN 'body-farmer' ELSE avatar_body END,
    avatar_eyes = CASE WHEN avatar_eyes IN ('eyes-violet') THEN 'eyes-brown' ELSE avatar_eyes END,
    avatar_top = CASE WHEN avatar_top IN ('top-purple', 'top-cyan') THEN 'top-farmer' ELSE avatar_top END,
    avatar_hair = CASE WHEN avatar_hair IN ('hair-dark', 'hair-pink') THEN 'hair-short' ELSE avatar_hair END,
    avatar_hair_style = CASE WHEN avatar_hair_style IN ('hair-dark', 'hair-pink') THEN 'hair-short' ELSE avatar_hair_style END,
    avatar_hair_color = CASE WHEN avatar_hair_color IN ('hair-dark') THEN 'hair-brown' ELSE avatar_hair_color END,
    avatar_shoes = CASE WHEN avatar_shoes IN ('shoes-farmer') THEN 'shoes-brown' ELSE avatar_shoes END;
