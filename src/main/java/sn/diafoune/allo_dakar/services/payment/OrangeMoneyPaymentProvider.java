package sn.diafoune.allo_dakar.services.payment;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import sn.diafoune.allo_dakar.commons.configs.PaymentGatewayProperties;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;

import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Orange Money WebPay : obtient un jeton OAuth, crée le paiement et renvoie payment_url vers
 * laquelle le passager est redirigé. Orange notifie ensuite notre notif_url (webhook) avec le
 * notif_token mémorisé dans provider_token.
 */
@Component
@RequiredArgsConstructor
public class OrangeMoneyPaymentProvider implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(OrangeMoneyPaymentProvider.class);

    private final PaymentGatewayProperties properties;
    private final RestClient restClient = RestClient.create();

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.ORANGE_MONEY;
    }

    @Override
    public boolean isAvailable() {
        return properties.orange().ready();
    }

    @Override
    public void execute(Payment payment) {
        PaymentGatewayProperties.Orange orange = properties.orange();
        String bookingUrl = properties.frontendUrl() + "/bookings/" + payment.getBooking().getId();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("merchant_key", orange.merchantKey());
        body.put("currency", orange.currency());
        body.put("order_id", payment.getPaymentReference());
        body.put("amount", payment.getAmount().setScale(0, RoundingMode.HALF_UP).longValue());
        body.put("return_url", bookingUrl + "?payment=return");
        body.put("cancel_url", bookingUrl + "?payment=error");
        body.put("notif_url", properties.publicBaseUrl() + "/api/v1/payments/webhooks/orange");
        body.put("lang", "fr");
        body.put("reference", payment.getPaymentReference());
        try {
            String token = fetchAccessToken(orange);
            Map<String, Object> response = restClient.post()
                    .uri(orange.baseUrl() + "/orange-money-webpay/" + orange.country() + "/v1/webpayment")
                    .headers(h -> h.setBearerAuth(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() { });
            if (response == null || response.get("payment_url") == null || response.get("notif_token") == null) {
                throw new IllegalStateException("Réponse Orange Money incomplète");
            }
            payment.setTransactionId(String.valueOf(response.get("pay_token")));
            payment.setProviderToken(String.valueOf(response.get("notif_token")));
            payment.setCheckoutUrl(String.valueOf(response.get("payment_url")));
            payment.setStatus(PaymentStatus.PROCESSING);
        } catch (RestClientException | IllegalStateException ex) {
            log.error("Échec de création du paiement Orange Money pour {} : {}", payment.getPaymentReference(), ex.getMessage());
            payment.setStatus(PaymentStatus.FAILED);
            payment.setFailedAt(Instant.now());
            payment.setFailureReason("Orange Money est momentanément indisponible. Réessayez dans un instant.");
        }
    }

    private String fetchAccessToken(PaymentGatewayProperties.Orange orange) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        Map<String, Object> response = restClient.post()
                .uri(orange.baseUrl() + "/oauth/v3/token")
                .header("Authorization", orange.authorization())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(new ParameterizedTypeReference<>() { });
        if (response == null || response.get("access_token") == null) {
            throw new IllegalStateException("Jeton Orange Money introuvable");
        }
        return String.valueOf(response.get("access_token"));
    }
}
