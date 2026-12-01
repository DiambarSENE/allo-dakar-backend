package sn.diafoune.keycloak.sms;

import org.jboss.logging.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Envoi des SMS depuis Keycloak, configuré par variables d'environnement du conteneur Keycloak (mêmes noms que le backend) :
 * SMS_PROVIDER = log (défaut : journalise le code, pour le développement) | twilio | orange,
 * TWILIO_ACCOUNT_SID, TWILIO_AUTH_TOKEN, TWILIO_FROM, ORANGE_SMS_AUTHORIZATION, ORANGE_SMS_SENDER, SMS_DEFAULT_COUNTRY_CODE.
 */
final class SmsGateway {

    private static final Logger LOG = Logger.getLogger(SmsGateway.class);
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Pattern ACCESS_TOKEN = Pattern.compile("\"access_token\"\\s*:\\s*\"([^\"]+)\"");

    private SmsGateway() {
    }

    static void send(String toE164, String message) throws IOException, InterruptedException {
        switch (env("SMS_PROVIDER", "log").toLowerCase()) {
            case "twilio" -> twilio(toE164, message);
            case "orange" -> orange(toE164, message);
            default -> LOG.infof("SMS (simulation) vers %s : %s", SmsOtpRequiredAction.mask(toE164), message);
        }
    }

    /** « 77 123 45 67 », « 00221… », « +221… » → « +221771234567 » ; null si invalide. */
    static String normalize(String raw) {
        if (raw == null) {
            return null;
        }
        String country = env("SMS_DEFAULT_COUNTRY_CODE", "221");
        String digits = raw.replaceAll("[\\s.\\-()]", "");
        if (digits.startsWith("+")) {
            return digits.substring(1).matches("\\d{8,15}") ? digits : null;
        }
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
            return digits.matches("\\d{8,15}") ? "+" + digits : null;
        }
        if (digits.matches("\\d{9}")) {
            return "+" + country + digits;
        }
        if (digits.startsWith(country) && digits.matches("\\d{8,15}")) {
            return "+" + digits;
        }
        return null;
    }

    private static void twilio(String to, String message) throws IOException, InterruptedException {
        String sid = require("TWILIO_ACCOUNT_SID");
        String auth = Base64.getEncoder().encodeToString((sid + ":" + require("TWILIO_AUTH_TOKEN")).getBytes(StandardCharsets.UTF_8));
        String body = "To=" + enc(to) + "&From=" + enc(require("TWILIO_FROM")) + "&Body=" + enc(message);
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.twilio.com/2010-04-01/Accounts/" + sid + "/Messages.json"))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Basic " + auth)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        check(HTTP.send(request, HttpResponse.BodyHandlers.ofString()), "Twilio");
    }

    private static void orange(String to, String message) throws IOException, InterruptedException {
        HttpRequest tokenRequest = HttpRequest.newBuilder(URI.create("https://api.orange.com/oauth/v3/token"))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", require("ORANGE_SMS_AUTHORIZATION"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials")).build();
        HttpResponse<String> tokenResponse = HTTP.send(tokenRequest, HttpResponse.BodyHandlers.ofString());
        check(tokenResponse, "Orange (jeton)");
        Matcher matcher = ACCESS_TOKEN.matcher(tokenResponse.body());
        if (!matcher.find()) {
            throw new IOException("Jeton Orange introuvable");
        }

        String sender = require("ORANGE_SMS_SENDER");
        String json = "{\"outboundSMSMessageRequest\":{\"address\":\"tel:" + to + "\",\"senderAddress\":\"" + sender
                + "\",\"outboundSMSTextMessage\":{\"message\":\"" + jsonEscape(message) + "\"}}}";
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create("https://api.orange.com/smsmessaging/v1/outbound/" + enc(sender) + "/requests"))
                .timeout(Duration.ofSeconds(10))
                .header("Authorization", "Bearer " + matcher.group(1))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build();
        check(HTTP.send(request, HttpResponse.BodyHandlers.ofString()), "Orange");
    }

    private static void check(HttpResponse<String> response, String provider) throws IOException {
        if (response.statusCode() / 100 != 2) {
            throw new IOException(provider + " a répondu " + response.statusCode());
        }
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String jsonEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
    }

    private static String require(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Variable d'environnement manquante : " + name);
        }
        return value;
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
