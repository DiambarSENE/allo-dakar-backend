package sn.diafoune.allo_dakar.web.dtos.refund;

import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Un remboursement en ligne à verser (ou déjà versé) à un passager. */
public record RefundResponse(
        UUID bookingId,
        String bookingReference,
        String passengerName,
        String passengerPhone,
        String tripLabel,
        PaymentMethod paymentMethod,
        String paymentTransactionId,
        BigDecimal refundAmount,
        Instant cancelledAt,
        String cancellationReason,
        Instant refundedAt,
        String refundReference
) {
}
