-- Codes SMS (OTP) de vérification du numéro de téléphone. Le code n'est jamais stocké en clair :
-- seul son hachage salé l'est, et la ligne est supprimée dès la vérification réussie.
CREATE TABLE phone_verifications (
    id UUID PRIMARY KEY,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    phone VARCHAR(20) NOT NULL,
    code_hash VARCHAR(64) NOT NULL,
    salt VARCHAR(32) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX idx_phone_verifications_user_created ON phone_verifications (user_id, created_at DESC);
