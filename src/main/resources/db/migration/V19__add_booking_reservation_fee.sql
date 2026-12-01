-- Frais de réservation facturés une fois par réservation, en plus du prix du trajet.
-- Les réservations existantes gardent 0 : leur total_amount ne change pas.
ALTER TABLE bookings ADD COLUMN reservation_fee NUMERIC(10,2) NOT NULL DEFAULT 0;
