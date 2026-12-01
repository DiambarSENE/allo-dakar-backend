package sn.diafoune.allo_dakar.commons.configs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/**
 * Règles métier configurables sans redéploiement de code — voir §48 Règle 4 : la contrainte
 * de vérification conducteur doit rester centralisée et facilement modifiable.
 *
 * @param bookingFee frais de réservation (FCFA) facturés UNE fois par réservation, en plus du
 *                   prix du trajet (places × prix par place) fixé par le conducteur.
 */
@ConfigurationProperties(prefix = "app.business")
public record BusinessRuleProperties(
        boolean driverVerificationRequiredToPublish,
        @DefaultValue("500") BigDecimal bookingFee
) {
}
