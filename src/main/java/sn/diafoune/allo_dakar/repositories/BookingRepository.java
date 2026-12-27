package sn.diafoune.allo_dakar.repositories;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    /** Vrai si au moins un passager a une réservation dans l'un de ces statuts sur ce trajet. */
    boolean existsByTripIdAndStatusIn(UUID tripId, Collection<BookingStatus> statuses);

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

    /**
     * Réservations en attente de paiement créées avant {@code cutoff}, sans paiement en ligne démarré
     * depuis {@code cutoff} (le passager est peut-être en train de payer). Les plus anciennes d'abord.
     */
    @Query("""
            select b.id
            from Booking b
            where b.status = sn.diafoune.allo_dakar.entities.enums.BookingStatus.PENDING
              and b.bookedAt < :cutoff
              and not exists (
                  select 1 from Payment p
                  where p.booking = b
                    and p.status = sn.diafoune.allo_dakar.entities.enums.PaymentStatus.PROCESSING
                    and p.createdAt >= :cutoff)
            order by b.bookedAt asc
            """)
    java.util.List<UUID> findExpirablePendingIds(@Param("cutoff") java.time.Instant cutoff, Pageable pageable);

    /**
     * Passe PENDING → EXPIRED, mais seulement si la réservation est toujours PENDING (mise à jour
     * atomique : un paiement qui la confirme au même instant l'emporte). Renvoie 1 si elle a expiré, 0 sinon.
     */
    @Modifying(flushAutomatically = true)
    @Query("""
            update Booking b
            set b.status = sn.diafoune.allo_dakar.entities.enums.BookingStatus.EXPIRED,
                b.cancelledAt = :now,
                b.cancellationReason = :reason,
                b.updatedAt = :now
            where b.id = :id
              and b.status = sn.diafoune.allo_dakar.entities.enums.BookingStatus.PENDING
            """)
    int markExpired(@Param("id") UUID id, @Param("now") java.time.Instant now, @Param("reason") String reason);

    /** Remboursements encore à verser (annulations de réservations payées). */
    Page<Booking> findByRefundAmountGreaterThanAndRefundedAtIsNull(java.math.BigDecimal amount, Pageable pageable);

    /** Remboursements déjà versés. */
    Page<Booking> findByRefundedAtIsNotNull(Pageable pageable);

    long countByRefundAmountGreaterThanAndRefundedAtIsNull(java.math.BigDecimal amount);

    /** Le passager a-t-il encore des réservations dans l'un de ces statuts ? */
    boolean existsByPassengerIdAndStatusIn(UUID passengerId, Collection<BookingStatus> statuses);

    /** Un remboursement est dû à ce passager et n'est pas encore versé. */
    boolean existsByPassengerIdAndRefundAmountGreaterThanAndRefundedAtIsNull(UUID passengerId, java.math.BigDecimal amount);

    /** Le conducteur (compte utilisateur) a-t-il encore des réservations dans l'un de ces statuts sur ses trajets ? */
    boolean existsByTripDriverUserIdAndStatusIn(UUID driverUserId, Collection<BookingStatus> statuses);
}
