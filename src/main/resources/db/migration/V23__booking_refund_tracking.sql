-- Suivi du remboursement en ligne : à rembourser tant que refunded_at est NULL et refund_amount > 0.
ALTER TABLE bookings ADD COLUMN refunded_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE bookings ADD COLUMN refund_reference VARCHAR(100);
CREATE INDEX idx_bookings_refund_due ON bookings (refund_amount) WHERE refund_amount > 0 AND refunded_at IS NULL;
