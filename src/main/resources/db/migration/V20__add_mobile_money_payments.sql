-- Paiements Mobile Money par redirection (Wave, Orange Money) :
--  * nouvelles méthodes WAVE et ORANGE_MONEY
--  * checkout_url : page de paiement du fournisseur vers laquelle on redirige le passager
--  * provider_token : jeton de notification du fournisseur (Orange Money) pour valider le webhook
ALTER TABLE payments DROP CONSTRAINT chk_payments_method;
ALTER TABLE payments ADD CONSTRAINT chk_payments_method CHECK (payment_method IN
    ('CASH','CARD','MOBILE_MONEY','WAVE','ORANGE_MONEY','BANK_TRANSFER','OTHER'));
ALTER TABLE payments ADD COLUMN checkout_url VARCHAR(500);
ALTER TABLE payments ADD COLUMN provider_token VARCHAR(200);
CREATE INDEX idx_payments_transaction ON payments (transaction_id);
CREATE INDEX idx_payments_provider_token ON payments (provider_token);
