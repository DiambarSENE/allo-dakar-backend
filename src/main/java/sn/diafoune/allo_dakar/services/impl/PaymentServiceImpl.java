package sn.diafoune.allo_dakar.services.impl;

import lombok.RequiredArgsConstructor;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.diafoune.allo_dakar.commons.utils.ReferenceGenerator;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.NotificationType;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.exceptions.BusinessException;
import sn.diafoune.allo_dakar.exceptions.ErrorCode;
import sn.diafoune.allo_dakar.exceptions.ForbiddenException;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.mappers.PaymentMapper;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.PaymentRepository;
import sn.diafoune.allo_dakar.services.interfaces.BookingService;
import sn.diafoune.allo_dakar.services.interfaces.NotificationService;
import sn.diafoune.allo_dakar.services.interfaces.PaymentService;
import sn.diafoune.allo_dakar.services.interfaces.UserService;
import sn.diafoune.allo_dakar.services.payment.PaymentProvider;
import sn.diafoune.allo_dakar.web.dtos.payment.CreatePaymentRequest;
import sn.diafoune.allo_dakar.web.dtos.payment.PaymentResponse;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Règle §48-3 : Booking.status ne passe à CONFIRMED que si un Payment atteint SUCCESS — c'est ici
 * que la bascule se fait, en appelant BookingService.confirmAfterPayment.
 */
@Service
@RequiredArgsConstructor
public class PaymentServiceImpl implements PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentServiceImpl.class);

    private final PaymentRepository paymentRepository;
    private final BookingRepository bookingRepository;
    private final UserService userService;
    private final BookingService bookingService;
    private final PaymentMapper paymentMapper;
    private final NotificationService notificationService;
    private final List<PaymentProvider> providers;

    @Override
    @Transactional
    public PaymentResponse initiate(UUID userId, CreatePaymentRequest request) {
        User user = userService.getEntityById(userId);
        Booking booking = bookingRepository.findById(request.bookingId())
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", request.bookingId()));

        if (!booking.getPassenger().getId().equals(userId)) {
            throw new ForbiddenException("Cette réservation n'appartient pas à cet utilisateur");
        }
        if (booking.getStatus() != BookingStatus.PENDING) {
            throw new BusinessException(ErrorCode.BOOKING_NOT_AVAILABLE,
                    "Cette réservation n'est plus en attente de paiement (statut : " + booking.getStatus() + ")");
        }

        Trip trip = booking.getTrip();
        if (trip != null && !trip.acceptsPaymentMethod(request.paymentMethod())) {
            throw new BusinessException(ErrorCode.PAYMENT_FAILED_ERROR,
                    "Le conducteur n'accepte pas ce moyen de paiement pour ce trajet");
        }
        if (request.paymentMethod() == PaymentMethod.CASH) {
            return initiateCash(user, booking);
        }

        Payment payment = Payment.builder()
                .paymentReference(ReferenceGenerator.paymentReference())
                .booking(booking)
                .user(user)
                .amount(booking.getTotalAmount())
                .paymentMethod(request.paymentMethod())
                .status(PaymentStatus.PROCESSING)
                .build();

        PaymentProvider provider = providers.stream()
                .filter(p -> p.supports(request.paymentMethod()))
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_FAILED_ERROR,
                        "Aucun fournisseur de paiement disponible pour " + request.paymentMethod()));

        if (!provider.isAvailable()) {
            throw new BusinessException(ErrorCode.PAYMENT_FAILED_ERROR,
                    "Ce moyen de paiement n'est pas disponible pour le moment");
        }

        provider.execute(payment);
        payment = paymentRepository.save(payment);

        booking.setPaymentStatus(payment.getStatus());
        bookingRepository.save(booking);

        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            log.info("PAYMENT_SUCCESS paymentId={} bookingId={}", payment.getId(), booking.getId());
            bookingService.confirmAfterPayment(booking.getId());
        } else if (payment.getStatus() == PaymentStatus.FAILED) {
            payment.setFailedAt(Instant.now());
            paymentRepository.save(payment);
            log.warn("PAYMENT_FAILED paymentId={} bookingId={}", payment.getId(), booking.getId());
            notificationService.notify(user, NotificationType.PAYMENT_FAILED,
                    "Paiement échoué", "Le paiement de votre réservation " + booking.getBookingReference() + " a échoué.");
        }

        return paymentMapper.toResponse(payment);
    }

    /**
     * Paiement en espèces : le passager règle le conducteur en main propre. La réservation est confirmée
     * tout de suite ; le paiement reste PENDING (rien n'est encaissé en ligne).
     */
    private PaymentResponse initiateCash(User user, Booking booking) {
        Payment payment = Payment.builder()
                .paymentReference(ReferenceGenerator.paymentReference())
                .booking(booking)
                .user(user)
                .amount(booking.getTotalAmount())
                .paymentMethod(PaymentMethod.CASH)
                .status(PaymentStatus.PENDING)
                .build();
        payment = paymentRepository.save(payment);
        log.info("PAYMENT_CASH paymentId={} bookingId={}", payment.getId(), booking.getId());
        bookingService.confirmCashBooking(booking.getId());
        return paymentMapper.toResponse(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentMethod> availableMethods(UUID bookingId, UUID userId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", bookingId));
        if (!booking.getPassenger().getId().equals(userId)) {
            throw new ForbiddenException("Cette réservation n'appartient pas à cet utilisateur");
        }
        Trip trip = booking.getTrip();
        List<PaymentMethod> methods = new ArrayList<>();
        if (trip != null && trip.getAcceptedPaymentMethods() != null
                && trip.getAcceptedPaymentMethods().contains(PaymentMethod.CASH)) {
            methods.add(PaymentMethod.CASH);
        }
        for (PaymentMethod method : availableMethods()) {
            if (trip == null || trip.acceptsPaymentMethod(method)) {
                methods.add(method);
            }
        }
        return methods;
    }

    private static final java.util.Set<PaymentMethod> ONLINE_METHODS =
            java.util.EnumSet.of(PaymentMethod.WAVE, PaymentMethod.ORANGE_MONEY, PaymentMethod.CARD);

    @Override
    public List<PaymentMethod> availableMethods() {
        // Décision produit : seuls Wave, Orange Money et la carte bancaire sont proposés aux passagers.
        return Arrays.stream(PaymentMethod.values())
                .filter(ONLINE_METHODS::contains)
                .filter(method -> providers.stream().anyMatch(p -> p.supports(method) && p.isAvailable()))
                .toList();
    }

    @Override
    @Transactional
    public void completeByTransactionId(String transactionId, boolean success, String reason, java.math.BigDecimal reportedAmount) {
        paymentRepository.findByTransactionId(transactionId)
                .ifPresentOrElse(payment -> {
                    // Garde-fou : un succès dont le montant ne correspond pas à celui facturé n'est jamais confirmé.
                    if (success && reportedAmount != null && reportedAmount.compareTo(payment.getAmount()) != 0) {
                        log.error("PAYMENT_AMOUNT_MISMATCH paymentId={} attendu={} reçu={}", payment.getId(), payment.getAmount(), reportedAmount);
                        applyProviderResult(payment, false, "Montant reçu différent du montant attendu");
                    } else {
                        applyProviderResult(payment, success, reason);
                    }
                },
                        () -> log.warn("PAYMENT_WEBHOOK_UNKNOWN transactionId={}", transactionId));
    }

    @Override
    @Transactional
    public void completeByProviderToken(String providerToken, boolean success, String reason) {
        paymentRepository.findByProviderToken(providerToken)
                .ifPresentOrElse(payment -> applyProviderResult(payment, success, reason),
                        () -> log.warn("PAYMENT_WEBHOOK_UNKNOWN providerToken inconnu"));
    }

    /** Idempotent : un webhook rejoué (les fournisseurs réessaient) ne refait rien. */
    private void applyProviderResult(Payment payment, boolean success, String reason) {
        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            return;
        }
        Booking booking = payment.getBooking();
        if (success) {
            payment.setStatus(PaymentStatus.SUCCESS);
            payment.setPaidAt(Instant.now());
            paymentRepository.save(payment);
            log.info("PAYMENT_SUCCESS paymentId={} bookingId={}", payment.getId(), booking.getId());
            if (booking.getStatus() == BookingStatus.PENDING) {
                bookingService.confirmAfterPayment(booking.getId());
            } else {
                // Argent reçu mais réservation plus en attente (annulée/expirée) : à traiter à la main.
                log.warn("PAYMENT_ORPHAN paymentId={} bookingId={} bookingStatus={}",
                        payment.getId(), booking.getId(), booking.getStatus());
            }
        } else {
            payment.setStatus(PaymentStatus.FAILED);
            payment.setFailedAt(Instant.now());
            payment.setFailureReason(reason);
            paymentRepository.save(payment);
            booking.setPaymentStatus(PaymentStatus.FAILED);
            bookingRepository.save(booking);
            log.warn("PAYMENT_FAILED paymentId={} bookingId={}", payment.getId(), booking.getId());
            notificationService.notify(payment.getUser(), NotificationType.PAYMENT_FAILED,
                    "Paiement échoué", "Le paiement de votre réservation " + booking.getBookingReference() + " a échoué.");
        }
    }

    @Override
    public PaymentResponse getById(UUID paymentId, UUID requestingUserId) {
        Payment payment = paymentRepository.findById(paymentId)
                .orElseThrow(() -> ResourceNotFoundException.of("Payment", paymentId));
        if (!payment.getUser().getId().equals(requestingUserId)) {
            throw new ForbiddenException("Ce paiement n'appartient pas à cet utilisateur");
        }
        return paymentMapper.toResponse(payment);
    }

    @Override
    public Page<PaymentResponse> listMine(UUID userId, Pageable pageable) {
        return paymentRepository.findByUserId(userId, pageable).map(paymentMapper::toResponse);
    }
}
