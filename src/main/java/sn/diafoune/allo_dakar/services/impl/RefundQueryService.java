package sn.diafoune.allo_dakar.services.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.PaymentRepository;
import sn.diafoune.allo_dakar.web.dtos.refund.RefundResponse;

import java.math.BigDecimal;

/**
 * Lecture des remboursements dus aux passagers, partagée par l'administration (qui les verse) et le
 * service client (qui les consulte seulement) : une seule façon de construire la liste.
 */
@Service
@RequiredArgsConstructor
public class RefundQueryService {

    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;

    /** @param done false = à rembourser ; true = déjà remboursés. */
    @Transactional(readOnly = true)
    public Page<RefundResponse> list(boolean done, Pageable pageable) {
        Page<Booking> bookings = done
                ? bookingRepository.findByRefundedAtIsNotNull(pageable)
                : bookingRepository.findByRefundAmountGreaterThanAndRefundedAtIsNull(BigDecimal.ZERO, pageable);
        return bookings.map(this::toResponse);
    }

    /** À appeler dans une transaction (le passager et le trajet sont chargés à la demande). */
    public RefundResponse toResponse(Booking b) {
        Payment payment = paymentRepository.findFirstByBookingIdAndStatus(b.getId(), PaymentStatus.SUCCESS).orElse(null);
        var trip = b.getTrip();
        return new RefundResponse(
                b.getId(), b.getBookingReference(),
                (b.getPassenger().getFirstName() + " " + b.getPassenger().getLastName()).trim(),
                b.getPassenger().getPhone(),
                trip.getDepartureCity() + " \u2192 " + trip.getDestinationCity() + " (" + trip.getDepartureDate() + ")",
                payment != null ? payment.getPaymentMethod() : null,
                payment != null ? payment.getTransactionId() : null,
                b.getRefundAmount(), b.getCancelledAt(), b.getCancellationReason(),
                b.getRefundedAt(), b.getRefundReference());
    }
}
