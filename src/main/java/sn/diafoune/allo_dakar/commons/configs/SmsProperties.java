package sn.diafoune.allo_dakar.commons.configs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Notifications SMS (passagers et conducteurs). Désactivées par défaut.
 *
 * @param provider           « log » (journalise seulement, pour le développement), « twilio » ou « orange »
 * @param defaultCountryCode indicatif ajouté aux numéros locaux à 9 chiffres (221 = Sénégal)
 */
@ConfigurationProperties(prefix = "app.sms")
public record SmsProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("log") String provider,
        @DefaultValue("221") String defaultCountryCode,
        @DefaultValue Twilio twilio,
        @DefaultValue Orange orange
) {
    public record Twilio(String accountSid, String authToken, String from) { }

    /** Orange SMS API : {@code authorization} = en-tête « Basic ... » du portail, {@code senderAddress} = « tel:+221XXXXXXXXX ». */
    public record Orange(String authorization, String senderAddress) { }
}
