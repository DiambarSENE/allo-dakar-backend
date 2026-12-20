package sn.diafoune.allo_dakar.services.impl;

import lombok.RequiredArgsConstructor;
import java.util.EnumSet;
import java.time.LocalDateTime;
import java.math.RoundingMode;
import sn.diafoune.allo_dakar.commons.utils.DateUtils;
import sn.diafoune.allo_dakar.commons.configs.CancellationProperties;
import sn.diafoune.allo_dakar.commons.configs.BusinessRuleProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.diafoune.allo_dakar.commons.utils.ReferenceGenerator;
import sn.diafoune.allo_dakar.entities.AuditLog;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.NotificationType;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.entities.enums.UserStatus;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.exceptions.BookingException;
import sn.diafoune.allo_dakar.exceptions.ErrorCode;
import sn.diafoune.allo_dakar.exceptions.ForbiddenException;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.mappers.BookingMapper;
import sn.diafoune.allo_dakar.repositories.AuditLogRepository;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.repositories.TripRepository;
import sn.diafoune.allo_dakar.services.interfaces.BookingService;
import sn.diafoune.allo_dakar.services.interfaces.NotificationService;
import sn.diafoune.allo_dakar.services.interfaces.PassengerService;
import sn.diafoune.allo_dakar.services.interfaces.UserService;
import sn.diafoune.allo_dakar.web.dtos.booking.BookingResponse;
import sn.diafoune.allo_dakar.web.dtos.booking.CreateBookingRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Voir SeatReservationService pour la stratégie de concurrence détaillée. Ici : orchestration
 * métier + retry borné (3 tentatives) sur conflit de version avant d'abandonner (409 au client,
 * qui peut réessayer — cas normal en cas de forte contention, pas une erreur applicative).
 */
@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private static final Logger log = LoggerFactory.getLogger(BookingServiceImpl.class);
    private static final int MAX_RETRY_ATTEMPTS = 3;

    private final BookingRepository bookingRepository;
    private final SeatReservationService seatReservationService;
    private final UserService userService;
    private final PassengerService passengerService;
    private final BookingMapper bookingMapper;
    private final NotificationService notificationService;
    private final UserRepository userRepository;
    private final TripRepository tripRepository;
    private final AuditLogRepository auditLogRepository;
    private final BusinessRuleProperties businessRuleProperties;
    private final CancellationProperties cancellationProperties;

    @Override
    @Transactional
    public BookingResponse create(UUID passengerUserId, CreateBookingRequest request) {
        User passenger = userService.getEntityById(passengerUserId);
        if (passenger.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException("Ce compte n'est pas autorisé à réserver (statut : " + passenger.getStatus() + ")");
        }
        passengerService.getOrCreateForUser(passenger);

        if (bookingRepository.existsByTripIdAndPassengerIdAndStatusIn(
                request.tripId(), passengerUserId, List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED))) {
            throw new BookingException(ErrorCode.CONFLICT,
                    "Une réservation active existe déjà pour ce trajet");
        }

        // SeatReservationService utilise REQUIRES_NEW pour isoler les retries de concurrence.
        // Le Trip retourné peut donc être détaché de cette transaction avec des relations LAZY
        // non initialisées. On le recharge ici avec driver.user avant toute notification/serialization.
        reserveSeatsWithRetry(request.tripId(), request.numberOfSeats());

        Trip reservedTrip = tripRepository.findByIdWithDriverUser(request.tripId())
                .orElseThrow(() -> ResourceNotFoundException.of("Trip", request.tripId()));

        // Total = prix du trajet (places × prix par place) + frais de réservation fixes par réservation.
        BigDecimal tripAmount = reservedTrip.getPricePerSeat().multiply(BigDecimal.valueOf(request.numberOfSeats()));
        BigDecimal reservationFee = businessRuleProperties.bookingFee();
        BigDecimal totalAmount = tripAmount.add(reservationFee);

        Booking booking = Booking.builder()
                .bookingReference(ReferenceGenerator.bookingReference())
                .trip(reservedTrip)
                .passenger(passenger)
                .numberOfSeats(request.numberOfSeats())
                .unitPrice(reservedTrip.getPricePerSeat())
                .reservationFee(reservationFee)
                .totalAmount(totalAmount)
                .status(BookingStatus.PENDING)
                .paymentStatus(PaymentStatus.PENDING)
                .bookedAt(Instant.now())
                .build();

        booking = bookingRepository.save(booking);
        log.info("BOOKING_CREATED bookingId={} tripId={} passengerId={}", booking.getId(), reservedTrip.getId(), passengerUserId);

        notificationService.notify(passenger, NotificationType.BOOKING_CREATED,
                "Réservation créée", "Votre réservation " + booking.getBookingReference() + " est en attente de paiement.");
        notificationService.notify(reservedTrip.getDriver().getUser(), NotificationType.BOOKING_CREATED,
                "Nouvelle réservation", booking.getNumberOfSeats() + " place(s) réservée(s) sur votre trajet.");

        return bookingMapper.toResponse(booking);
    }

    /**
     * Chaque tentative s'exécute dans sa propre transaction (REQUIRES_NEW, voir
     * SeatReservationService) : un conflit de version n'invalide donc pas le persistence context
     * de cette méthode, qui peut simplement relire l'état courant et retenter.
     */
    private Trip reserveSeatsWithRetry(UUID tripId, int seats) {
        ObjectOptimisticLockingFailureException lastFailure = null;
        for (int attempt = 1; attempt <= MAX_RETRY_ATTEMPTS; attempt++) {
            try {
                return seatReservationService.reserveSeats(tripId, seats);
            } catch (ObjectOptimisticLockingFailureException ex) {
                lastFailure = ex;
                log.warn("Conflit de version sur Trip {} (tentative {}/{})", tripId, attempt, MAX_RETRY_ATTEMPTS);
            }
        }
        throw lastFailure;
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getById(UUID bookingId, UUID requestingUserId) {
        Booking booking = getEntity(bookingId);
        boolean isPassenger = booking.getPassenger().getId().equals(requestingUserId);
        boolean isDriver = booking.getTrip().getDriver().getUser().getId().equals(requestingUserId);
        if (!isPassenger && !isDriver) {
            throw new ForbiddenException("Vous n'avez pas accès à cette réservation");
        }
        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional(readOnly = true)
    public BookingResponse getByIdForStaff(UUID bookingId) {
        return bookingMapper.toStaffResponse(getEntity(bookingId));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BookingResponse> listMine(UUID passengerUserId, Pageable pageable) {
        return bookingRepository.findByPassengerId(passengerUserId, pageable).map(bookingMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<BookingResponse> listForDriver(UUID driverUserId, Pageable pageable) {
        return bookingRepository.findByTripDriverUserId(driverUserId, pageable).map(bookingMapper::toResponse);
    }

    @Override
    @Transactional
    public BookingResponse confirmAfterPayment(UUID bookingId) {
        Booking booking = getEntity(bookingId);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setPaymentStatus(PaymentStatus.SUCCESS);
        booking.setConfirmedAt(Instant.now());
        booking = bookingRepository.save(booking);

        log.info("BOOKING_CONFIRMED bookingId={}", booking.getId());
        String cashText = booking.getPaymentMethod() == PaymentMethod.CASH
                ? " Vous réglerez le prix du trajet au conducteur en espèces." : "";
        notificationService.notify(booking.getPassenger(), NotificationType.BOOKING_CONFIRMED,
                "Réservation confirmée", "Votre réservation " + booking.getBookingReference() + " est confirmée." + cashText);

        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional
    public BookingResponse confirmCashBooking(UUID bookingId) {
        Booking booking = getEntity(bookingId);
        booking.setStatus(BookingStatus.CONFIRMED);
        booking.setConfirmedAt(Instant.now());
        // paymentStatus reste PENDING : rien n'a été encaissé en ligne.
        booking = bookingRepository.save(booking);

        log.info("BOOKING_CONFIRMED_CASH bookingId={}", booking.getId());
        notificationService.notify(booking.getPassenger(), NotificationType.BOOKING_CONFIRMED,
                "Réservation confirmée",
                "Votre réservation " + booking.getBookingReference() + " est confirmée. Vous réglerez le conducteur en espèces.");

        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional
    public BookingResponse cancel(UUID bookingId, UUID requestingUserId, String reason) {
        Booking booking = getEntity(bookingId);
        boolean isPassenger = booking.getPassenger().getId().equals(requestingUserId);
        boolean isDriver = booking.getTrip().getDriver().getUser().getId().equals(requestingUserId);
        if (!isPassenger && !isDriver) {
            throw new ForbiddenException("Vous n'avez pas le droit d'annuler cette réservation");
        }
        // Le passager est soumis à la politique d'annulation ; le conducteur qui annule rembourse tout.
        return doCancel(booking, reason, isPassenger ? Canceller.PASSENGER : Canceller.DRIVER, true);
    }

    @Override
    @Transactional
    public BookingResponse cancelOnBehalf(UUID bookingId, UUID staffUserId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BadRequestException("Un motif est requis pour annuler une réservation pour le compte d'un utilisateur");
        }
        Booking booking = getEntity(bookingId);
        BookingResponse response = doCancel(booking, reason, Canceller.STAFF, true);

        User staff = userRepository.findById(staffUserId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", staffUserId));
        auditLogRepository.save(AuditLog.builder()
                .actor(staff)
                .entityType("Booking")
                .entityId(booking.getId())
                .action("BOOKING_CANCELLED_BY_STAFF")
                .details(reason)
                .build());
        log.info("BOOKING_CANCELLED_BY_STAFF bookingId={} staffUserId={} reason={}", booking.getId(), staffUserId, reason);

        return response;
    }

    @Override
    @Transactional
    public void cancelAllForTrip(UUID tripId, String reason) {
        // Les places n'ont pas à être libérées : le trajet lui-même est annulé.
        bookingRepository.findActivePassengersByTripId(tripId, EnumSet.of(BookingStatus.PENDING, BookingStatus.CONFIRMED))
                .forEach(booking -> doCancel(booking, reason, Canceller.DRIVER, false));
    }

    private enum Canceller { PASSENGER, DRIVER, STAFF }

    /**
     * Logique d'annulation partagée. Remboursement d'une réservation PAYÉE :
     * - passager : jusqu'à {@code windowHours} h avant le départ, {@code refundPercent} % du prix du trajet
     *   (les frais de réservation ne sont jamais remboursés) ; au-delà, annulation refusée ;
     * - conducteur ou équipe : remboursement intégral (trajet + frais), le passager n'y est pour rien.
     * Réservation en espèces (seuls les frais payés en ligne) : rien pour le passager, les frais si le
     * conducteur ou l'équipe annule.
     * Une réservation non payée peut toujours être annulée, sans remboursement.
     */
    private BookingResponse doCancel(Booking booking, String reason, Canceller canceller, boolean releaseSeatsIfNeeded) {
        if (booking.getStatus() == BookingStatus.COMPLETED || booking.getStatus() == BookingStatus.CANCELLED) {
            throw new BookingException(ErrorCode.CONFLICT, "Cette réservation ne peut plus être annulée");
        }

        BigDecimal refund = BigDecimal.ZERO;
        // Espèces : seuls les frais ont été payés en ligne, le trajet n'a pas encore été réglé au conducteur.
        boolean tripPaidInCash = booking.getPaymentMethod() == PaymentMethod.CASH;
        if (booking.getPaymentStatus() == PaymentStatus.SUCCESS) {
            // Passager en espèces : rien à rembourser (frais non remboursables), donc pas de délai à appliquer.
            if (canceller == Canceller.PASSENGER && !tripPaidInCash) {
                Trip trip = booking.getTrip();
                LocalDateTime departure = LocalDateTime.of(trip.getDepartureDate(), trip.getDepartureTime());
                LocalDateTime now = LocalDateTime.now(DateUtils.SENEGAL_ZONE);
                if (now.isAfter(departure.minusHours(cancellationProperties.windowHours()))) {
                    throw new BadRequestException("Annulation impossible moins de " + cancellationProperties.windowHours()
                            + " h avant le départ. Contactez le service client.");
                }
                refund = booking.getUnitPrice()
                        .multiply(BigDecimal.valueOf(booking.getNumberOfSeats()))
                        .multiply(BigDecimal.valueOf(cancellationProperties.refundPercent()))
                        .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
            } else if (canceller != Canceller.PASSENGER) {
                refund = tripPaidInCash ? booking.getReservationFee() : booking.getTotalAmount();
            }
        }

        // Règle §48-9 : libérer les places uniquement si elles avaient bien été décomptées
        // (PENDING ou CONFIRMED — pas REJECTED, qui n'a jamais consommé de places).
        boolean shouldReleaseSeats = releaseSeatsIfNeeded && (booking.getStatus() == BookingStatus.PENDING
                || booking.getStatus() == BookingStatus.CONFIRMED);

        booking.setStatus(BookingStatus.CANCELLED);
        booking.setCancelledAt(Instant.now());
        booking.setCancellationReason(reason);
        if (refund.signum() > 0) {
            booking.setRefundAmount(refund);
            booking.setPaymentStatus(PaymentStatus.REFUNDED);
        }
        booking = bookingRepository.save(booking);

        if (shouldReleaseSeats) {
            seatReservationService.releaseSeats(booking.getTrip().getId(), booking.getNumberOfSeats());
        }

        log.info("BOOKING_CANCELLED bookingId={} by={} refund={} reason={}", booking.getId(), canceller, refund, reason);
        String refundText = refund.signum() > 0
                ? " Un remboursement de " + refund.toPlainString() + " FCFA vous sera versé (les frais de réservation ne sont pas remboursables"
                  + (canceller == Canceller.PASSENGER ? ")." : " sauf annulation par le conducteur).")
                : "";
        notificationService.notify(booking.getPassenger(), NotificationType.BOOKING_CANCELLED,
                "Réservation annulée", "Votre réservation " + booking.getBookingReference() + " a été annulée." + refundText);

        return bookingMapper.toResponse(booking);
    }

    @Override
    @Transactional
    public void markCompleted(UUID bookingId) {
        Booking booking = getEntity(bookingId);
        booking.setStatus(BookingStatus.COMPLETED);
        booking.setCompletedAt(Instant.now());
        bookingRepository.save(booking);
    }

    private Booking getEntity(UUID bookingId) {
        return bookingRepository.findById(bookingId)
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", bookingId));
    }
}
