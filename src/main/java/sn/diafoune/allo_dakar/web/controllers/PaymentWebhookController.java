package sn.diafoune.allo_dakar.web.controllers;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.springframework.boot.json.JsonParserFactory;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.commons.configs.PaymentGatewayProperties;
import sn.diafoune.allo_dakar.services.interfaces.PaymentService;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;

/**
 * Webhooks publics (voir SecurityConfig) appelés par Wave et Orange Money. Aucun jeton utilisateur :
 * l'authenticité est vérifiée par la signature HMAC (Wave) ou par le notif_token secret (Orange).
 */
@RestController
@RequestMapping("/api/v1/payments/webhooks")
@RequiredArgsConstructor
public class PaymentWebhookController {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookController.class);
    private static final Set<String> ORANGE_FAILURE = Set.of("FAILED", "EXPIRED", "CANCELLED", "CANCELED");

    private final PaymentService paymentService;
    private final PaymentGatewayProperties properties;

    @PostMapping("/wave")
    public ResponseEntity<Void> wave(@RequestBody String body,
                                     @RequestHeader(value = "Wave-Signature", required = false) String signature) {
        String secret = properties.wave().webhookSecret();
        if (secret == null || secret.isBlank() || !validWaveSignature(body, signature, secret)) {
            log.warn("WAVE_WEBHOOK_REJECTED signature absente ou invalide");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        try {
            Map<String, Object> root = parse(body);
            String type = text(root.get("type"));
            String sessionId = root.get("data") instanceof Map<?, ?> data ? text(data.get("id")) : "";
            java.math.BigDecimal amount = null;
            if (root.get("data") instanceof Map<?, ?> data && data.get("amount") != null) {
                try {
                    amount = new java.math.BigDecimal(String.valueOf(data.get("amount")));
                } catch (NumberFormatException ignored) {
                    // montant illisible : on n'applique pas la vérification plutôt que de bloquer un vrai paiement
                }
            }
            if ("checkout.session.completed".equals(type)) {
                paymentService.completeByTransactionId(sessionId, true, null, amount);
            } else if ("checkout.session.payment_failed".equals(type)) {
                paymentService.completeByTransactionId(sessionId, false, "Paiement refusé par Wave", null);
            }
            return ResponseEntity.ok().build();
        } catch (Exception ex) {
            log.error("WAVE_WEBHOOK_ERROR {}", ex.getMessage());
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/orange")
    public ResponseEntity<Void> orange(@RequestBody String body) {
        try {
            Map<String, Object> root = parse(body);
            String notifToken = text(root.get("notif_token"));
            String status = text(root.get("status")).toUpperCase();
            if (notifToken.isBlank()) {
                return ResponseEntity.badRequest().build();
            }
            if ("SUCCESS".equals(status)) {
                paymentService.completeByProviderToken(notifToken, true, null);
            } else if (ORANGE_FAILURE.contains(status)) {
                paymentService.completeByProviderToken(notifToken, false, "Paiement " + status.toLowerCase() + " sur Orange Money");
            }
            return ResponseEntity.ok().build();
        } catch (Exception ex) {
            log.error("ORANGE_WEBHOOK_ERROR {}", ex.getMessage());
            return ResponseEntity.badRequest().build();
        }
    }

    /** Analyse JSON via le parseur de Spring Boot (indépendant de la version de Jackson). */
    private static Map<String, Object> parse(String json) {
        return JsonParserFactory.getJsonParser().parseMap(json);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /** En-tête Wave-Signature : « t=<horodatage>,v1=<HMAC-SHA256 hex de horodatage+corps> ». */
    private boolean validWaveSignature(String body, String header, String secret) {
        if (header == null) {
            return false;
        }
        String timestamp = null;
        java.util.List<String> signatures = new java.util.ArrayList<>();
        for (String part : header.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2 && kv[0].equals("t")) timestamp = kv[1];
            if (kv.length == 2 && kv[0].equals("v1")) signatures.add(kv[1]);
        }
        if (timestamp == null || signatures.isEmpty()) {
            return false;
        }
        // Anti-rejeu : un webhook capturé ne doit pas être réutilisable plus de 5 minutes après son émission.
        try {
            long ageSeconds = Math.abs(java.time.Instant.now().getEpochSecond() - Long.parseLong(timestamp));
            if (ageSeconds > 300) {
                return false;
            }
        } catch (NumberFormatException ex) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String expected = HexFormat.of().formatHex(mac.doFinal((timestamp + body).getBytes(StandardCharsets.UTF_8)));
            return signatures.stream().anyMatch(s ->
                    MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            return false;
        }
    }
}
