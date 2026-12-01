package sn.diafoune.allo_dakar.commons.configs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Vérification du numéro de téléphone par code SMS (OTP).
 *
 * @param required   si vrai ET si les SMS sont activés, réserver et publier un trajet exigent un numéro vérifié
 *                   (sans SMS, personne ne pourrait recevoir de code : l'exigence est alors ignorée)
 * @param codeTtlMinutes durée de validité d'un code
 * @param maxAttempts    essais autorisés par code
 * @param resendCooldownSeconds délai minimal avant de redemander un code
 * @param maxSendsPerHour       codes envoyés au maximum par heure et par utilisateur (coût SMS et abus)
 */
@ConfigurationProperties(prefix = "app.phone-verification")
public record PhoneVerificationProperties(
        @DefaultValue("true") boolean required,
        @DefaultValue("10") int codeTtlMinutes,
        @DefaultValue("5") int maxAttempts,
        @DefaultValue("60") int resendCooldownSeconds,
        @DefaultValue("5") int maxSendsPerHour
) {
}
