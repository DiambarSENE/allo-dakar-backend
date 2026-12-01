package sn.diafoune.allo_dakar.services.sms;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Fournisseur par défaut : n'envoie rien, journalise le SMS (développement et tests). */
@Component
@ConditionalOnProperty(prefix = "app.sms", name = "provider", havingValue = "log", matchIfMissing = true)
public class LoggingSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingSmsSender.class);

    @Override
    public void send(String toE164, String message) {
        log.info("SMS (simulation) vers {} : {}", mask(toE164), message);
    }

    /** Les numéros sont des données personnelles : on ne journalise que les 3 derniers chiffres. */
    static String mask(String phone) {
        return phone == null || phone.length() < 4 ? "***" : "*".repeat(phone.length() - 3) + phone.substring(phone.length() - 3);
    }
}
