package sn.diafoune.allo_dakar.services.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sn.diafoune.allo_dakar.commons.configs.BookingExpiryProperties;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.NotificationType;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.PaymentRepository;
import sn.diafoune.allo_dakar.services.interfaces.NotificationService;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Annule les réservations restées en attente de paiement trop longtemps : sans cela, une
 * réservation abandonnée garde ses places et empêche le passager de réserver à nouveau le même trajet.
 *
 * Règles :
 * - une réservation PENDING créée il y a plus de {@code pendingMinutes} minutes expire ;
 * - elle est épargnée si un paiement en ligne a démarré depuis moins de {@code pendingMinutes} minutes
 *   (le passager est peut-être en train de payer sur Wave / Orange Money) ;
 * - chaque réservation est traitée dans sa propre transaction : un échec n'empêche pas les autres ;
 * - le passage PENDING → EXPIRED est une mise à jour conditionnelle : si un paiement confirme la
 *   réservation au même instant, l'expiration n'a pas lieu.
 */
@Component
public class BookingExpirationJob {

    private static final Logger log = LoggerFactory.getLogger(BookingExpirationJob.class);
    private static final int BATCH_SIZE = 200;
    private static final int RELEASE_ATTEMPTS = 3;

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final SeatReservationService seatReservationService;
    private final NotificationService notificationService;
    private final BookingExpiryProperties properties;
    private final TransactionTemplate transactionTemplate;

    public BookingExpirationJob(BookingRepository bookingRepository,
                                PaymentRepository paymentRepository,
                                SeatReservationService seatReservationService,
                                NotificationService notificationService,
                                BookingExpiryProperties properties,
                                PlatformTransactionManager transactionManager) {
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.seatReservationService = seatReservationService;
        this.notificationService = notificationService;
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /** Vérifie chaque minute (intervalle réglable avec APP_BOOKING_EXPIRY_CHECK_MS). */
    @Scheduled(fixedDelayString = "${app.booking-expiry.check-interval-ms:60000}",
            initialDelayString = "${app.booking-expiry.check-interval-ms:60000}")
    public int expirePendingBookings() {
        return expirePendingBookings(Instant.now());
    }

    /** Version testable : [now] est l'instant de référence. Renvoie le nombre de réservations expirées. */
    public int expirePendingBookings(Instant now) {
        if (!properties.enabled()) {
            return 0;
        }
        Instant cutoff = now.minus(Duration.ofMinutes(properties.pendingMinutes()));
        List<UUID> ids = bookingRepository.findExpirablePendingIds(cutoff, PageRequest.of(0, BATCH_SIZE));
        int expired = 0;
        for (UUID id : ids) {
            try {
                if (Boolean.TRUE.equals(transactionTemplate.execute(status -> expireOne(id, now)))) {
                    expired++;
                }
            } catch (RuntimeException ex) {
                // Rien n'est modifié pour cette réservation (transaction annulée) : nouvel essai à la prochaine passe.
                log.error("BOOKING_EXPIRATION_FAILED bookingId={}", id, ex);
            }
        }
        if (expired > 0) {
            log.info("BOOKING_EXPIRATION_JOB expiredCount={}", expired);
        }
        return expired;
    }

    /** À appeler dans une transaction. Renvoie true si la réservation vient d'expirer. */
    private boolean expireOne(UUID bookingId, Instant now) {
        Booking booking = bookingRepository.findById(bookingId).orElse(null);
        if (booking == null || booking.getStatus() != BookingStatus.PENDING) {
            return false;
        }
        // Valeurs lues avant la mise à jour groupée (qui ne rafraîchit pas l'entité en mémoire).
        UUID tripId = booking.getTrip().getId();
        int seats = booking.getNumberOfSeats();
        String reference = booking.getBookingReference();
        var passenger = booking.getPassenger();

        int updated = bookingRepository.markExpired(bookingId, now,
                "Non payée dans les " + properties.pendingMinutes() + " minutes");
        if (updated == 0) {
            return false; // confirmée ou annulée entre-temps
        }

        // Les paiements jamais terminés sont clos pour qu'ils ne traînent pas « en cours ».
        for (Payment payment : paymentRepository.findByBookingId(bookingId)) {
            if (payment.getStatus() == PaymentStatus.PENDING || payment.getStatus() == PaymentStatus.PROCESSING) {
                payment.setStatus(PaymentStatus.FAILED);
                payment.setFailedAt(now);
                payment.setFailureReason("Réservation expirée : paiement non terminé à temps");
                paymentRepository.save(payment);
            }
        }

        releaseSeatsWithRetry(tripId, seats);

        notificationService.notify(passenger, NotificationType.BOOKING_CANCELLED,
                "Réservation expirée",
                "Votre réservation " + reference + " a expiré faute de paiement. Les places ont été libérées : "
                        + "vous pouvez réserver à nouveau.");
        log.info("BOOKING_EXPIRED bookingId={} tripId={} seats={}", bookingId, tripId, seats);
        return true;
    }

    /**
     * Si la libération échoue, l'exception remonte et la transaction de la réservation est annulée :
     * elle reste PENDING et sera reprise à la prochaine passe (pas de places perdues).
     */
    private void releaseSeatsWithRetry(UUID tripId, int seats) {
        ObjectOptimisticLockingFailureException last = null;
        for (int attempt = 1; attempt <= RELEASE_ATTEMPTS; attempt++) {
            try {
                seatReservationService.releaseSeats(tripId, seats);
                return;
            } catch (ObjectOptimisticLockingFailureException ex) {
                last = ex;
                log.warn("Conflit de version sur Trip {} à la libération (tentative {}/{})", tripId, attempt, RELEASE_ATTEMPTS);
            }
        }
        throw last;
    }
}
