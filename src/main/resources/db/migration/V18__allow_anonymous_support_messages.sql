-- Chat flottant du site public : un visiteur non connecté peut écrire au service client
-- (téléphone + message) sans compte ; un utilisateur connecté n'a plus à ressaisir son numéro.
ALTER TABLE support_messages ALTER COLUMN user_id DROP NOT NULL;
ALTER TABLE support_messages ALTER COLUMN phone_number DROP NOT NULL;
