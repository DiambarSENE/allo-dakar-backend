-- Performance : la recherche de trajets filtre toujours sur les statuts PUBLISHED/FULL et trie par date.
-- idx_trips_search (V7) commence par la ville, inutilisable pour la liste par défaut ni pour les
-- recherches par correspondance partielle (unaccent + LIKE '%...%').
CREATE INDEX IF NOT EXISTS idx_trips_open_by_date
    ON trips (departure_date, departure_time)
    WHERE status IN ('PUBLISHED', 'FULL');

-- Liste des notifications d'un utilisateur, de la plus récente à la plus ancienne.
CREATE INDEX IF NOT EXISTS idx_notifications_recipient_created
    ON notifications (recipient_id, created_at DESC);

-- Réservations d'un passager (écran « Mes réservations »), triées par date.
CREATE INDEX IF NOT EXISTS idx_bookings_passenger_created
    ON bookings (passenger_id, created_at DESC);
