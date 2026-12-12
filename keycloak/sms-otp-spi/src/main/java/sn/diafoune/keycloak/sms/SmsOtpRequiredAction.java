package sn.diafoune.keycloak.sms;

import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.keycloak.authentication.RequiredActionContext;
import org.keycloak.authentication.RequiredActionProvider;
import org.keycloak.models.UserModel;
import org.keycloak.sessions.AuthenticationSessionModel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Action requise exécutée à la création du compte (puis à chaque changement de numéro) : envoie un code SMS à 6
 * chiffres au numéro de l'attribut utilisateur « phoneNumber » et ne laisse poursuivre qu'avec le bon code.
 *
 * <p>Résultat : l'attribut « phoneNumberVerified » vaut « true » et « phoneVerifiedNumber » mémorise le numéro vérifié.
 * Les mappers du scope standard « phone » exposent ensuite les claims phone_number / phone_number_verified, que le
 * backend Allo Dakar lit à la première connexion.
 */
public class SmsOtpRequiredAction implements RequiredActionProvider {

    static final String ID = "verify-phone-sms";

    static final String ATTR_PHONE = "phoneNumber";
    static final String ATTR_VERIFIED = "phoneNumberVerified";
    static final String ATTR_VERIFIED_NUMBER = "phoneVerifiedNumber";

    private static final String NOTE_HASH = "sms_otp_hash";
    private static final String NOTE_SALT = "sms_otp_salt";
    private static final String NOTE_EXPIRES = "sms_otp_expires";
    private static final String NOTE_ATTEMPTS = "sms_otp_attempts";
    private static final String NOTE_SENDS = "sms_otp_sends";
    private static final String NOTE_LAST_SEND = "sms_otp_last_send";

    private static final int CODE_TTL_SECONDS = 600;
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_SENDS = 3;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final String FORM = "login-sms-otp.ftl";

    private static final Logger LOG = Logger.getLogger(SmsOtpRequiredAction.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Déclenchée si un numéro est présent et n'a pas encore été vérifié (nouveau compte ou numéro modifié). */
    @Override
    public void evaluateTriggers(RequiredActionContext context) {
        UserModel user = context.getUser();
        String phone = SmsGateway.normalize(user.getFirstAttribute(ATTR_PHONE));
        if (phone == null) {
            return; // pas de numéro : on ne bloque pas la connexion (le backend gère ce cas dans « Mon profil »)
        }
        if (!phone.equals(user.getFirstAttribute(ATTR_VERIFIED_NUMBER))) {
            user.setSingleAttribute(ATTR_VERIFIED, "false");
            user.addRequiredAction(ID);
        }
    }

    @Override
    public void requiredActionChallenge(RequiredActionContext context) {
        String phone = SmsGateway.normalize(context.getUser().getFirstAttribute(ATTR_PHONE));
        if (phone == null) {
            context.challenge(form(context, "-", "smsOtpNoPhone"));
            return;
        }
        if (phoneTaken(context, phone)) {
            context.challenge(form(context, mask(phone), "smsOtpPhoneTaken"));
            return;
        }
        AuthenticationSessionModel session = context.getAuthenticationSession();
        // Un code encore valide n'est pas renvoyé à chaque affichage de la page (rafraîchissement, retour arrière).
        if (session.getAuthNote(NOTE_HASH) != null && !expired(session)) {
            context.challenge(form(context, mask(phone), null));
            return;
        }
        sendCodeAndChallenge(context, phone, null);
    }

    @Override
    public void processAction(RequiredActionContext context) {
        MultivaluedMap<String, String> params = context.getHttpRequest().getDecodedFormParameters();
        UserModel user = context.getUser();
        String phone = SmsGateway.normalize(user.getFirstAttribute(ATTR_PHONE));
        if (phone == null) {
            context.challenge(form(context, "-", "smsOtpNoPhone"));
            return;
        }
        if (phoneTaken(context, phone)) {
            context.challenge(form(context, mask(phone), "smsOtpPhoneTaken"));
            return;
        }
        AuthenticationSessionModel session = context.getAuthenticationSession();

        if (params.containsKey("resend")) {
            sendCodeAndChallenge(context, phone, null);
            return;
        }
        if (session.getAuthNote(NOTE_HASH) == null || expired(session)) {
            sendCodeAndChallenge(context, phone, "smsOtpExpired");
            return;
        }
        int attempts = intNote(session, NOTE_ATTEMPTS);
        if (attempts >= MAX_ATTEMPTS) {
            clear(session);
            sendCodeAndChallenge(context, phone, "smsOtpTooManyAttempts");
            return;
        }

        String code = params.getFirst("code") == null ? "" : params.getFirst("code").trim();
        String expected = session.getAuthNote(NOTE_HASH);
        String received = hash(session.getAuthNote(NOTE_SALT), user.getId(), phone, code);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), received.getBytes(StandardCharsets.UTF_8))) {
            session.setAuthNote(NOTE_ATTEMPTS, String.valueOf(attempts + 1));
            context.challenge(form(context, mask(phone), "smsOtpInvalid"));
            return;
        }

        user.setSingleAttribute(ATTR_VERIFIED, "true");
        user.setSingleAttribute(ATTR_VERIFIED_NUMBER, phone);
        user.removeRequiredAction(ID);
        clear(session);
        LOG.infof("PHONE_VERIFIED user=%s", user.getId());
        context.success();
    }

    @Override
    public void close() {
    }

    /** Un numéro vérifié ne peut appartenir qu'à un seul compte : il sert d'identifiant de connexion. */
    private boolean phoneTaken(RequiredActionContext context, String phone) {
        String me = context.getUser().getId();
        return context.getSession().users()
                .searchForUserByUserAttributeStream(context.getRealm(), ATTR_VERIFIED_NUMBER, phone)
                .anyMatch(u -> !u.getId().equals(me));
    }

    private void sendCodeAndChallenge(RequiredActionContext context, String phone, String message) {
        AuthenticationSessionModel session = context.getAuthenticationSession();
        long now = Instant.now().getEpochSecond();

        if (now - longNote(session, NOTE_LAST_SEND) < RESEND_COOLDOWN_SECONDS && session.getAuthNote(NOTE_HASH) != null) {
            context.challenge(form(context, mask(phone), "smsOtpCooldown"));
            return;
        }
        if (intNote(session, NOTE_SENDS) >= MAX_SENDS) {
            context.challenge(form(context, mask(phone), "smsOtpTooManySends"));
            return;
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String salt = HexFormat.of().formatHex(randomBytes());
        try {
            SmsGateway.send(phone, "Allo Dakar : votre code de vérification est " + code
                    + ". Il expire dans " + (CODE_TTL_SECONDS / 60) + " min. Ne le communiquez à personne.");
        } catch (Exception ex) {
            LOG.warnf("SMS_FAILED user=%s : %s", context.getUser().getId(), ex.getMessage());
            context.challenge(form(context, mask(phone), "smsOtpSendFailed"));
            return;
        }

        session.setAuthNote(NOTE_SALT, salt);
        session.setAuthNote(NOTE_HASH, hash(salt, context.getUser().getId(), phone, code));
        session.setAuthNote(NOTE_EXPIRES, String.valueOf(now + CODE_TTL_SECONDS));
        session.setAuthNote(NOTE_ATTEMPTS, "0");
        session.setAuthNote(NOTE_LAST_SEND, String.valueOf(now));
        session.setAuthNote(NOTE_SENDS, String.valueOf(intNote(session, NOTE_SENDS) + 1));
        context.challenge(form(context, mask(phone), message));
    }

    private Response form(RequiredActionContext context, String maskedPhone, String errorKey) {
        var form = context.form().setAttribute("phoneMasked", maskedPhone);
        if (errorKey != null) {
            form = form.setError(errorKey);
        }
        return form.createForm(FORM);
    }

    private boolean expired(AuthenticationSessionModel session) {
        return Instant.now().getEpochSecond() > longNote(session, NOTE_EXPIRES);
    }

    private void clear(AuthenticationSessionModel session) {
        for (String key : new String[] {NOTE_HASH, NOTE_SALT, NOTE_EXPIRES, NOTE_ATTEMPTS}) {
            session.removeAuthNote(key);
        }
    }

    private static int intNote(AuthenticationSessionModel session, String key) {
        String v = session.getAuthNote(key);
        return v == null ? 0 : Integer.parseInt(v);
    }

    private static long longNote(AuthenticationSessionModel session, String key) {
        String v = session.getAuthNote(key);
        return v == null ? 0L : Long.parseLong(v);
    }

    /** « +221771234567 » → « +221 •••• 567 » : on ne réaffiche jamais le numéro en entier. */
    static String mask(String phone) {
        return phone.length() < 8 ? "***" : phone.substring(0, 4) + " •••• " + phone.substring(phone.length() - 3);
    }

    static String hash(String salt, String userId, String phone, String code) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest((salt + ":" + userId + ":" + phone + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] randomBytes() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return bytes;
    }
}
