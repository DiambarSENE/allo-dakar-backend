-- Montant à rembourser au passager lors de l'annulation d'une réservation payée
-- (50 % du prix du trajet si annulation par le passager dans les délais ; tout si annulation par le conducteur).
ALTER TABLE bookings ADD COLUMN refund_amount NUMERIC(10,2) NOT NULL DEFAULT 0;
