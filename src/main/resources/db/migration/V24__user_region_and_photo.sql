-- Région et photo de profil de chaque utilisateur (tous rôles).
-- La photo est stockée dans la table users (bytea) mais n'est PAS mappée sur l'entité JPA :
-- elle est lue/écrite par requêtes dédiées pour ne jamais être chargée dans les listes d'utilisateurs.
ALTER TABLE users ADD COLUMN region VARCHAR(40);
ALTER TABLE users ADD COLUMN photo BYTEA;
ALTER TABLE users ADD COLUMN photo_content_type VARCHAR(40);
ALTER TABLE users ADD COLUMN photo_updated_at TIMESTAMP WITH TIME ZONE;
