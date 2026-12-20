package sn.diafoune.keycloak.sms;

import org.jboss.logging.Logger;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Google reCAPTCHA v2 (case « Je ne suis pas un robot ») pour l'inscription progressive.
 *
 * <p>Clés lues dans la configuration de l'étape (engrenage dans la console Keycloak), sinon dans les variables
 * d'environnement RECAPTCHA_SITE_KEY, RECAPTCHA_SECRET et RECAPTCHA_USE_NET (true = domaine recaptcha.net).
 * Sans clés, le CAPTCHA est désactivé (développement).
 */
final class Recaptcha {

    static final String CFG_SITE_KEY = "recaptcha.site.key";
    static final String CFG_SECRET = "recaptcha.secret";
    static final String CFG_USE_NET = "recaptcha.use.net";
    static final String RESPONSE_PARAM = "g-recaptcha-response";

    private static final Logger LOG = Logger.getLogger(Recaptcha.class);
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Pattern SUCCESS = Pattern.compile("\"success\"\\s*:\\s*true");

    private final String siteKey;
    private final String secret;
    private final String domain;

    private Recaptcha(String siteKey, String secret, boolean useNet) {
        this.siteKey = siteKey;
        this.secret = secret;
        this.domain = useNet ? "recaptcha.net" : "google.com";
    }

    /** null si aucune clé n'est configurée. */
    static Recaptcha from(Map<String, String> config) {
        String siteKey = value(config, CFG_SITE_KEY, "RECAPTCHA_SITE_KEY");
        String secret = value(config, CFG_SECRET, "RECAPTCHA_SECRET");
        if (siteKey == null || secret == null) {
            return null;
        }
        return new Recaptcha(siteKey, secret, "true".equalsIgnoreCase(value(config, CFG_USE_NET, "RECAPTCHA_USE_NET")));
    }

    String siteKey() {
        return siteKey;
    }

    String scriptUrl(String languageTag) {
        return "https://www." + domain + "/recaptcha/api.js?hl=" + URLEncoder.encode(languageTag, StandardCharsets.UTF_8);
    }

    /** Vérifie le jeton auprès de Google. Toute erreur (réseau, jeton absent) vaut refus. */
    boolean verify(String token, String remoteIp) {
        if (token == null || token.isBlank()) {
            return false;
        }
        String body = "secret=" + enc(secret) + "&response=" + enc(token) + (remoteIp == null ? "" : "&remoteip=" + enc(remoteIp));
        HttpRequest request = HttpRequest.newBuilder(URI.create("https://www." + domain + "/recaptcha/api/siteverify"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            boolean ok = response.statusCode() == 200 && SUCCESS.matcher(response.body()).find();
            if (!ok) {
                // error-codes de Google (ex. invalid-input-secret, timeout-or-duplicate) : utile au diagnostic.
                LOG.warnf("RECAPTCHA_REJECTED status=%d body=%s", response.statusCode(), response.body().replaceAll("\\s+", " "));
            }
            return ok;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ex) {
            LOG.warnf("RECAPTCHA_UNREACHABLE %s", ex.getMessage());
            return false;
        }
    }

    private static String value(Map<String, String> config, String key, String env) {
        String v = config == null ? null : config.get(key);
        if (v == null || v.isBlank()) {
            v = System.getenv(env);
        }
        return v == null || v.isBlank() ? null : v.trim();
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
