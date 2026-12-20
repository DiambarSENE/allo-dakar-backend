-- Un conducteur qui accepte Wave ou Orange Money accepte les deux : le passager choisit entre eux.
-- Trajets existants n'acceptant que l'un des deux : on ajoute l'autre.
INSERT INTO trip_payment_methods (trip_id, payment_method)
SELECT DISTINCT t.trip_id, m.payment_method
FROM trip_payment_methods t
CROSS JOIN (VALUES ('WAVE'), ('ORANGE_MONEY')) AS m(payment_method)
WHERE t.payment_method IN ('WAVE', 'ORANGE_MONEY')
ON CONFLICT (trip_id, payment_method) DO NOTHING;
