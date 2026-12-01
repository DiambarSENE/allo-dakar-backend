package sn.diafoune.allo_dakar.services.sms;

import org.junit.jupiter.api.Test;
import sn.diafoune.allo_dakar.commons.configs.SmsProperties;

import sn.diafoune.allo_dakar.exceptions.BadRequestException;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Normalisation des numéros vers le format international E.164 (Sénégal par défaut). */
class SmsNotificationServiceTest {

    private final SmsNotificationService service = new SmsNotificationService(
            new SmsProperties(true, "log", "221",
                    new SmsProperties.Twilio(null, null, null), new SmsProperties.Orange(null, null)),
            (to, message) -> { });

    @Test
    void normalizesLocalAndInternationalNumbers() {
        assertThat(service.normalize("77 123 45 67")).isEqualTo("+221771234567");
        assertThat(service.normalize("771234567")).isEqualTo("+221771234567");
        assertThat(service.normalize("+221 77 123 45 67")).isEqualTo("+221771234567");
        assertThat(service.normalize("00221771234567")).isEqualTo("+221771234567");
        assertThat(service.normalize("221771234567")).isEqualTo("+221771234567");
    }

    @Test
    void rejectsInvalidNumbers() {
        assertThat(service.normalize(null)).isNull();
        assertThat(service.normalize("")).isNull();
        assertThat(service.normalize("abc")).isNull();
        assertThat(service.normalize("1234")).isNull();
    }

    @Test
    void sendNowSendsToNormalizedNumber() {
        List<String> sent = new ArrayList<>();
        SmsNotificationService enabled = new SmsNotificationService(
                new SmsProperties(true, "log", "221", new SmsProperties.Twilio(null, null, null), new SmsProperties.Orange(null, null)),
                (to, message) -> sent.add(to + "|" + message));

        enabled.sendNow("77 123 45 67", "Bonjour");

        assertThat(sent).containsExactly("+221771234567|Bonjour");
    }

    @Test
    void sendNowFailsWhenDisabledOrNumberInvalid() {
        SmsNotificationService disabled = new SmsNotificationService(
                new SmsProperties(false, "log", "221", new SmsProperties.Twilio(null, null, null), new SmsProperties.Orange(null, null)),
                (to, message) -> { });

        assertThatThrownBy(() -> disabled.sendNow("771234567", "Bonjour")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.sendNow("abc", "Bonjour")).isInstanceOf(BadRequestException.class);
    }
}
