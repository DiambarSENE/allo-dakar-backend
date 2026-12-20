package sn.diafoune.allo_dakar.web.dtos.payment;

import jakarta.validation.constraints.NotNull;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;

import java.util.UUID;

/**
 * @param paymentMethod    façon dont le passager règle le trajet (CASH = en main propre au conducteur).
 * @param feePaymentMethod avec CASH seulement : moyen en ligne (Wave, Orange Money...) utilisé pour
 *                         payer les frais de réservation. Ignoré pour les autres moyens.
 */
public record CreatePaymentRequest(
        @NotNull UUID bookingId,
        @NotNull PaymentMethod paymentMethod,
        PaymentMethod feePaymentMethod
) {
    public CreatePaymentRequest(UUID bookingId, PaymentMethod paymentMethod) {
        this(bookingId, paymentMethod, null);
    }
}
