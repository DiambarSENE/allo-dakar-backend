package sn.diafoune.allo_dakar.commons.configs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Passerelles de paiement Mobile Money. Chaque fournisseur est désactivé par défaut : il n'est
 * proposé aux passagers que s'il est activé ET que ses identifiants sont renseignés.
 *
 * @param frontendUrl   URL publique du frontend (retour du passager après paiement)
 * @param publicBaseUrl URL publique du backend (les fournisseurs y envoient leurs webhooks :
 *                      elle doit être joignable depuis Internet)
 */
@ConfigurationProperties(prefix = "app.payments")
public record PaymentGatewayProperties(
        @DefaultValue("http://localhost:4200") String frontendUrl,
        @DefaultValue("http://localhost:8081") String publicBaseUrl,
        @DefaultValue Mock mock,
        @DefaultValue Wave wave,
        @DefaultValue Orange orange
) {
    /** Paiements simulés (développement et tests uniquement) : réussissent sans aucun débit réel. */
    public record Mock(@DefaultValue("false") boolean enabled) { }

    /** Wave Checkout API : clé d'API (Bearer) et secret de signature des webhooks. */
    public record Wave(
            @DefaultValue("false") boolean enabled,
            String apiKey,
            String webhookSecret,
            @DefaultValue("https://api.wave.com") String baseUrl
    ) {
        public boolean ready() { return enabled && apiKey != null && !apiKey.isBlank(); }
    }

    /**
     * Orange Money WebPay : {@code authorization} est l'en-tête « Basic ... » fourni par le portail
     * développeur Orange ; {@code country} vaut « sn » en production et « dev » en sandbox
     * (avec la devise « OUV »).
     */
    public record Orange(
            @DefaultValue("false") boolean enabled,
            String authorization,
            String merchantKey,
            @DefaultValue("sn") String country,
            @DefaultValue("XOF") String currency,
            @DefaultValue("https://api.orange.com") String baseUrl
    ) {
        public boolean ready() {
            return enabled && authorization != null && !authorization.isBlank()
                    && merchantKey != null && !merchantKey.isBlank();
        }
    }
}
