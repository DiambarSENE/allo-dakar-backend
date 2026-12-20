-- Façon dont le passager règle le trajet. CASH : seuls les frais de réservation sont payés en ligne,
-- le prix du trajet est remis en espèces au conducteur. NULL pour les réservations existantes.
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS payment_method VARCHAR(20);
