-- Moyens de paiement acceptés par le conducteur pour un trajet : espèces, Wave, Orange Money.
CREATE TABLE trip_payment_methods (
    trip_id        UUID        NOT NULL REFERENCES trips(id) ON DELETE CASCADE,
    payment_method VARCHAR(20) NOT NULL,
    PRIMARY KEY (trip_id, payment_method),
    CONSTRAINT chk_trip_payment_methods CHECK (payment_method IN ('CASH', 'WAVE', 'ORANGE_MONEY'))
);

-- Trajets déjà publiés : le comportement actuel est conservé (paiement en ligne Wave ou Orange Money).
INSERT INTO trip_payment_methods (trip_id, payment_method)
SELECT t.id, m.payment_method
FROM trips t
CROSS JOIN (VALUES ('WAVE'), ('ORANGE_MONEY')) AS m(payment_method);
