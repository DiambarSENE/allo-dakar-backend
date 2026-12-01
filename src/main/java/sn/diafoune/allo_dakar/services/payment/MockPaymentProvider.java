package sn.diafoune.allo_dakar.services.payment;

import org.springframework.stereotype.Component;
import sn.diafoune.allo_dakar.commons.configs.PaymentGatewayProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.LoggerFactory;
import org.slf4j.Logger;
import lombok.RequiredArgsConstructor;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Provider de démonstration : toute méthode de paiement non explicitement intégrée passe par
 * ici et est marquée SUCCESS immédiatement (mock). À remplacer par de vrais providers
 * (MobileMoneyPaymentProvider, CardPaymentProvider...) dès qu'une spécification technique et des
 * identifiants fournisseur réels sont disponibles — voir §16, ne jamais prétendre le contraire.
 */
@Component
@RequiredArgsConstructor
public class MockPaymentProvider implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(MockPaymentProvider.class);

    private final PaymentGatewayProperties properties;

    @PostConstruct
    void warnIfEnabled() {
        if (properties.mock().enabled()) {
            log.warn("PAIEMENTS SIMULÉS ACTIFS (app.payments.mock.enabled=true) : tout paiement réussit sans argent réel. "
                    + "Ne JAMAIS activer en production.");
        }
    }

    /** Sécurité : sans activation explicite, ce provider est indisponible (aucun paiement gratuit possible). */
    @Override
    public boolean isAvailable() {
        return properties.mock().enabled();
    }

    @Override
    public boolean supports(PaymentMethod method) {
        // Wave et Orange Money ont leurs propres providers (redirection) : jamais de faux succès.
        return method != PaymentMethod.WAVE && method != PaymentMethod.ORANGE_MONEY;
    }

    @Override
    public void execute(Payment payment) {
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setTransactionId("MOCK-" + UUID.randomUUID());
        payment.setPaidAt(Instant.now());
    }
}
