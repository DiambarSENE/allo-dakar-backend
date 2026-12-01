package sn.diafoune.allo_dakar.services.payment;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import sn.diafoune.allo_dakar.commons.configs.PaymentGatewayProperties;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;

import java.math.RoundingMode;
import java.time.Instant;
import java.util.Map;

/**
 * Wave Checkout API : crée une session de paiement et renvoie l'URL Wave (wave_launch_url) vers
 * laquelle le passager est redirigé. Le paiement reste PROCESSING jusqu'au webhook Wave
 * (voir PaymentWebhookController), qui le passe à SUCCESS ou FAILED.
 */
@Component
@RequiredArgsConstructor
public class WavePaymentProvider implements PaymentProvider {

    private static final Logger log = LoggerFactory.getLogger(WavePaymentProvider.class);

    private final PaymentGatewayProperties properties;
    private final RestClient restClient = RestClient.create();

    @Override
    public boolean supports(PaymentMethod method) {
        return method == PaymentMethod.WAVE;
    }

    @Override
    public boolean isAvailable() {
        return properties.wave().ready();
    }

    @Override
    public void execute(Payment payment) {
        String bookingUrl = properties.frontendUrl() + "/bookings/" + payment.getBooking().getId();
        Map<String, Object> body = Map.of(
                "amount", payment.getAmount().setScale(0, RoundingMode.HALF_UP).toPlainString(),
                "currency", "XOF",
                "client_reference", payment.getPaymentReference(),
                "success_url", bookingUrl + "?payment=return",
                "error_url", bookingUrl + "?payment=error");
        try {
            Map<String, Object> response = restClient.post()
                    .uri(properties.wave().baseUrl() + "/v1/checkout/sessions")
                    .headers(h -> h.setBearerAuth(properties.wave().apiKey()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() { });
            if (response == null || response.get("wave_launch_url") == null) {
                throw new IllegalStateException("Réponse Wave sans wave_launch_url");
            }
            payment.setTransactionId(String.valueOf(response.get("id")));
            payment.setCheckoutUrl(String.valueOf(response.get("wave_launch_url")));
            payment.setStatus(PaymentStatus.PROCESSING);
        } catch (RestClientException | IllegalStateException ex) {
            log.error("Échec de création de la session Wave pour {} : {}", payment.getPaymentReference(), ex.getMessage());
            payment.setStatus(PaymentStatus.FAILED);
            payment.setFailedAt(Instant.now());
            payment.setFailureReason("Wave est momentanément indisponible. Réessayez dans un instant.");
        }
    }
}
