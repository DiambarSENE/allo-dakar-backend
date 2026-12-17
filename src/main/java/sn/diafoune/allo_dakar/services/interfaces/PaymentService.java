package sn.diafoune.allo_dakar.services.interfaces;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import sn.diafoune.allo_dakar.web.dtos.payment.CreatePaymentRequest;
import sn.diafoune.allo_dakar.web.dtos.payment.PaymentResponse;

import java.util.UUID;

public interface PaymentService {

    /**
     * Délègue l'exécution effective à un PaymentProvider (abstraction — voir services.payment).
     * Aucun fournisseur réel (Orange Money, Wave, Stripe...) n'est intégré ; seul un provider
     * MOCK est branché tant qu'aucune spécification technique n'est fournie (voir §16).
     */
    PaymentResponse initiate(UUID userId, CreatePaymentRequest request);

    /** Moyens de paiement réellement disponibles (providers actifs et configurés). */
    java.util.List<sn.diafoune.allo_dakar.entities.enums.PaymentMethod> availableMethods();

    /**
     * Moyens de paiement proposés au passager pour une réservation : ceux que le conducteur accepte
     * pour ce trajet (espèces, Wave, Orange Money), limités aux moyens réellement disponibles.
     */
    java.util.List<sn.diafoune.allo_dakar.entities.enums.PaymentMethod> availableMethods(UUID bookingId, UUID userId);

    /** Webhook Wave : résultat d'une session de paiement (identifiée par son id de session). */
    void completeByTransactionId(String transactionId, boolean success, String reason, java.math.BigDecimal reportedAmount);

    /** Webhook Orange Money : résultat identifié par le notif_token mémorisé à la création. */
    void completeByProviderToken(String providerToken, boolean success, String reason);

    PaymentResponse getById(UUID paymentId, UUID requestingUserId);

    Page<PaymentResponse> listMine(UUID userId, Pageable pageable);
}
