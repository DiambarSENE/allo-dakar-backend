package sn.diafoune.allo_dakar.web.controllers;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.commons.utils.PaginationUtils;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.enums.NotificationType;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.PaymentRepository;
import sn.diafoune.allo_dakar.services.interfaces.NotificationService;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.common.PagedResponse;
import sn.diafoune.allo_dakar.web.dtos.refund.MarkRefundedRequest;
import sn.diafoune.allo_dakar.web.dtos.refund.RefundResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Remboursements en ligne à verser aux passagers après annulation d'une réservation payée.
 * L'administrateur envoie l'argent (Wave / Orange Money, vers le numéro du passager) puis le marque
 * ici comme remboursé. ADMIN uniquement (/api/v1/admin/**).
 */
@RestController
@RequestMapping("/api/v1/admin/refunds")
@RequiredArgsConstructor
public class AdminRefundController {

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final NotificationService notificationService;

    /** @param done false (défaut) = à rembourser ; true = déjà remboursés. */
    @GetMapping
    @Transactional(readOnly = true)
    public PagedResponse<RefundResponse> list(@RequestParam(defaultValue = "false") boolean done,
                                                @RequestParam(required = false) Integer page,
                                                @RequestParam(required = false) Integer size) {
        var pageable = PaginationUtils.of(page, size, "cancelledAt", "desc");
        Page<Booking> bookings = done
                ? bookingRepository.findByRefundedAtIsNotNull(pageable)
                : bookingRepository.findByRefundAmountGreaterThanAndRefundedAtIsNull(BigDecimal.ZERO, pageable);
        return PagedResponse.of("Remboursements récupérés", bookings.map(this::toResponse));
    }

    @PostMapping("/{bookingId}/done")
    @Transactional
    public ApiResponse<RefundResponse> markDone(@PathVariable UUID bookingId,
                                                  @Valid @RequestBody(required = false) MarkRefundedRequest request) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> ResourceNotFoundException.of("Booking", bookingId));
        if (booking.getRefundAmount() == null || booking.getRefundAmount().signum() <= 0) {
            throw new BadRequestException("Cette réservation n'a aucun remboursement à verser");
        }
        if (booking.getRefundedAt() != null) {
            throw new BadRequestException("Ce remboursement a déjà été marqué comme effectué");
        }
        booking.setRefundedAt(Instant.now());
        String reference = request != null && request.reference() != null ? request.reference().trim() : null;
        booking.setRefundReference(reference == null || reference.isEmpty() ? null : reference);
        booking = bookingRepository.save(booking);

        notificationService.notify(booking.getPassenger(), NotificationType.BOOKING_CANCELLED,
                "Remboursement effectué",
                "Votre remboursement de " + booking.getRefundAmount().toPlainString() + " FCFA pour la réservation "
                        + booking.getBookingReference() + " a été versé.");
        return ApiResponse.of("Remboursement marqué comme effectué", toResponse(booking));
    }

    private RefundResponse toResponse(Booking b) {
        Payment payment = paymentRepository.findFirstByBookingIdAndStatus(b.getId(), PaymentStatus.SUCCESS).orElse(null);
        var trip = b.getTrip();
        return new RefundResponse(
                b.getId(), b.getBookingReference(),
                (b.getPassenger().getFirstName() + " " + b.getPassenger().getLastName()).trim(),
                b.getPassenger().getPhone(),
                trip.getDepartureCity() + " → " + trip.getDestinationCity() + " (" + trip.getDepartureDate() + ")",
                payment != null ? payment.getPaymentMethod() : null,
                payment != null ? payment.getTransactionId() : null,
                b.getRefundAmount(), b.getCancelledAt(), b.getCancellationReason(),
                b.getRefundedAt(), b.getRefundReference());
    }
}
