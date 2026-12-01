package sn.diafoune.allo_dakar.services.sms;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import sn.diafoune.allo_dakar.commons.configs.SmsProperties;

/** Twilio Programmable SMS (API REST, authentification Basic accountSid:authToken). */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.sms", name = "provider", havingValue = "twilio")
public class TwilioSmsSender implements SmsSender {

    private final SmsProperties properties;
    private final RestClient restClient = RestClient.create();

    @Override
    public void send(String toE164, String message) {
        SmsProperties.Twilio twilio = properties.twilio();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("To", toE164);
        form.add("From", twilio.from());
        form.add("Body", message);
        restClient.post()
                .uri("https://api.twilio.com/2010-04-01/Accounts/{sid}/Messages.json", twilio.accountSid())
                .headers(h -> h.setBasicAuth(twilio.accountSid(), twilio.authToken()))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .toBodilessEntity();
    }
}
