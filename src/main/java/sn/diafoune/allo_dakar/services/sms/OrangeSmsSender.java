package sn.diafoune.allo_dakar.services.sms;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import sn.diafoune.allo_dakar.commons.configs.SmsProperties;

import java.util.Map;

/** Orange SMS API (Sonatel) : jeton OAuth puis envoi via smsmessaging/v1/outbound. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.sms", name = "provider", havingValue = "orange")
public class OrangeSmsSender implements SmsSender {

    private static final String BASE = "https://api.orange.com";

    private final SmsProperties properties;
    private final RestClient restClient = RestClient.create();

    @Override
    public void send(String toE164, String message) {
        SmsProperties.Orange orange = properties.orange();
        String token = fetchToken(orange);
        Map<String, Object> body = Map.of("outboundSMSMessageRequest", Map.of(
                "address", "tel:" + toE164,
                "senderAddress", orange.senderAddress(),
                "outboundSMSTextMessage", Map.of("message", message)));
        // senderAddress est passé en variable de gabarit : Spring l'encode (« tel%3A%2B221… »), comme l'exige l'API.
        restClient.post()
                .uri(BASE + "/smsmessaging/v1/outbound/{sender}/requests", orange.senderAddress())
                .headers(h -> h.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
    }

    private String fetchToken(SmsProperties.Orange orange) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        Map<String, Object> response = restClient.post()
                .uri(BASE + "/oauth/v3/token")
                .header("Authorization", orange.authorization())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
        if (response == null || response.get("access_token") == null) {
            throw new IllegalStateException("Jeton Orange SMS introuvable");
        }
        return String.valueOf(response.get("access_token"));
    }
}
