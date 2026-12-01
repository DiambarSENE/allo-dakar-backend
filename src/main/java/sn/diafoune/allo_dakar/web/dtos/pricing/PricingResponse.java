package sn.diafoune.allo_dakar.web.dtos.pricing;

import java.math.BigDecimal;

/** Tarification publique : permet d'afficher les frais de réservation avant même de se connecter. */
public record PricingResponse(
        BigDecimal reservationFee,
        String currency,
        /** Annulation possible jusqu'à N heures avant le départ… */
        int cancellationWindowHours,
        /** …avec remboursement de X % du prix du trajet (frais de réservation non remboursables). */
        int refundPercent,
        /** Vrai si réserver / publier exige un numéro de téléphone vérifié par SMS. */
        boolean phoneVerificationRequired) {
}
