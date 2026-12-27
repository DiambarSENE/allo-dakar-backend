-- Date à laquelle un compte a été supprimé (données personnelles effacées, historique conservé sans nom).
ALTER TABLE users ADD COLUMN IF NOT EXISTS anonymized_at TIMESTAMP WITH TIME ZONE;
