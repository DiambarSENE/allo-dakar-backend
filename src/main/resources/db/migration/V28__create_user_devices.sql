-- Appareils depuis lesquels un compte se connecte : sert à la sécurité du compte (retrouver un
-- utilisateur, repérer un compte utilisé sur plusieurs appareils). Aucune donnée matérielle
-- permanente n'est collectée : install_id est un identifiant aléatoire créé par l'application à
-- son installation (il change si l'application est réinstallée).
CREATE TABLE user_devices (
    id             UUID PRIMARY KEY,
    user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    install_id     VARCHAR(64) NOT NULL,
    platform       VARCHAR(20) NOT NULL,
    brand          VARCHAR(80),
    model          VARCHAR(120),
    os_version     VARCHAR(60),
    app_version    VARCHAR(30),
    locale         VARCHAR(20),
    last_ip        VARCHAR(45),
    first_seen_at  TIMESTAMP NOT NULL,
    last_seen_at   TIMESTAMP NOT NULL,
    created_at     TIMESTAMP NOT NULL,
    updated_at     TIMESTAMP NOT NULL,
    CONSTRAINT uk_user_devices_user_install UNIQUE (user_id, install_id),
    CONSTRAINT chk_user_devices_platform CHECK (platform IN ('ANDROID', 'IOS', 'WEB', 'OTHER'))
);

CREATE INDEX idx_user_devices_install ON user_devices (install_id);
CREATE INDEX idx_user_devices_user ON user_devices (user_id, last_seen_at DESC);
