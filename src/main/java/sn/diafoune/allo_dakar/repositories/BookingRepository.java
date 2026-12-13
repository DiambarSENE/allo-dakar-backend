package sn.diafoune.allo_dakar.repositories;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface BookingRepository extends JpaRepository<Booking, UUID> {

    Page<Booking> findByPassengerId(UUID passengerId, Pageable pageable);

    /** Trip.driver est un DriverProfile, pas un User. */
    Page<Booking> findByTripDriverUserId(UUID userId, Pageable pageable);

    Optional<Booking> findByBookingReference(String bookingReference);

    boolean existsByTripIdAndPassengerIdAndStatusIn(UUID tripId, UUID passengerId, Collection<BookingStatus> statuses);

    /**
     * Réservations d'un trajet avec le passager chargé dans la même requête.
     * Les réservations annulées/rejetées/expirées ne représentent plus des passagers
     * actuellement pris en compte sur le trajet.
     */
    @Query("""
            select b
            from Booking b
            join fetch b.passenger p
            where b.trip.id = :tripId
              and b.status in :statuses
            order by b.bookedAt asc
            """)
    java.util.List<Booking> findActivePassengersByTripId(
            @Param("tripId") UUID tripId,
            @Param("statuses") Collection<BookingStatus> statuses);

    /** Remboursements encore à verser (annulations de réservations payées). */
    Page<Booking> findByRefundAmountGreaterThanAndRefundedAtIsNull(java.math.BigDecimal amount, Pageable pageable);

    /** Remboursements déjà versés. */
    Page<Booking> findByRefundedAtIsNotNull(Pageable pageable);

    long countByRefundAmountGreaterThanAndRefundedAtIsNull(java.math.BigDecimal amount);

    /** Le passager a-t-il encore des réservations dans l'un de ces statuts ? */
    boolean existsByPassengerIdAndStatusIn(UUID passengerId, Collection<BookingStatus> statuses);

    /** Le conducteur (compte utilisateur) a-t-il encore des réservations dans l'un de ces statuts sur ses trajets ? */
    boolean existsByTripDriverUserIdAndStatusIn(UUID driverUserId, Collection<BookingStatus> statuses);
}
