package sn.diafoune.keycloak.sms;

import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import org.jboss.logging.Logger;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.authentication.Authenticator;
import org.keycloak.events.Details;
import org.keycloak.events.EventType;
import org.keycloak.forms.login.LoginFormsProvider;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserCredentialModel;
import org.keycloak.models.UserModel;
import org.keycloak.policy.PasswordPolicyManagerProvider;
import org.keycloak.policy.PolicyError;
import org.keycloak.sessions.AuthenticationSessionModel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Inscription progressive AndeTukki, à lier comme « Registration flow » (voir KEYCLOAK-2FA.md) :
 * <ol>
 *   <li>identity : prénom, nom, téléphone (+ reCAPTCHA, avant tout envoi de SMS) ;</li>
 *   <li>otp : code à 6 chiffres envoyé par SMS au numéro saisi ;</li>
 *   <li>role : PASSENGER ou DRIVER ;</li>
 *   <li>account : e-mail facultatif, mot de passe et confirmation.</li>
 * </ol>
 * Les réponses restent dans la session d'inscription (notes) : le compte Keycloak n'est créé qu'à la dernière étape,
 * avec un numéro déjà vérifié. Il n'y a donc jamais de compte « à moitié inscrit ».
 *
 * <p>Le choix DRIVER est seulement enregistré (attribut « accountType ») : le rôle DRIVER reste donné par le backend
 * après validation des documents du conducteur.
 */
public class ProgressiveRegistration implements Authenticator {

    static final String STEP_IDENTITY = "identity";
    static final String STEP_OTP = "otp";
    static final String STEP_ROLE = "role";
    static final String STEP_ACCOUNT = "account";
    private static final List<String> STEPS = List.of(STEP_IDENTITY, STEP_OTP, STEP_ROLE, STEP_ACCOUNT);
    private static final List<String> ROLES = List.of("PASSENGER", "DRIVER");

    static final String ATTR_ACCOUNT_TYPE = "accountType";

    private static final String FORM = "register-progressive.ftl";

    private static final String N_STEP = "reg_step";
    private static final String N_FIRST = "reg_first_name";
    private static final String N_LAST = "reg_last_name";
    private static final String N_PHONE_INPUT = "reg_phone_input";
    private static final String N_PHONE = "reg_phone";
    private static final String N_PHONE_OK = "reg_phone_verified";
    private static final String N_ROLE = "reg_role";
    private static final String N_CAPTCHA = "reg_captcha_ok";
    private static final String N_OTP_HASH = "reg_otp_hash";
    private static final String N_OTP_SALT = "reg_otp_salt";
    private static final String N_OTP_EXPIRES = "reg_otp_expires";
    private static final String N_OTP_ATTEMPTS = "reg_otp_attempts";
    private static final String N_OTP_SENDS = "reg_otp_sends";
    private static final String N_OTP_LAST_SEND = "reg_otp_last_send";

    private static final int CODE_TTL_SECONDS = 600;
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_SENDS = 3;
    private static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final int MAX_NAME_LENGTH = 100;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private static final Logger LOG = Logger.getLogger(ProgressiveRegistration.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    @Override
    public void authenticate(AuthenticationFlowContext context) {
        context.challenge(page(context, step(context.getAuthenticationSession()), null));
    }

    @Override
    public void action(AuthenticationFlowContext context) {
        MultivaluedMap<String, String> params = context.getHttpRequest().getDecodedFormParameters();
        String step = step(context.getAuthenticationSession());
        // Formulaire d'une autre étape (retour arrière du navigateur, deux onglets) : on réaffiche l'étape en cours.
        if (!step.equals(params.getFirst("step"))) {
            context.challenge(page(context, step, null));
            return;
        }
        switch (step) {
            case STEP_IDENTITY -> identity(context, params);
            case STEP_OTP -> otp(context, params);
            case STEP_ROLE -> role(context, params);
            default -> account(context, params);
        }
    }

    // ---------------------------------------------------------------- Étape 1 : nom, prénom, téléphone

    private void identity(AuthenticationFlowContext context, MultivaluedMap<String, String> params) {
        AuthenticationSessionModel session = context.getAuthenticationSession();
        String first = trim(params.getFirst("firstName"));
        String last = trim(params.getFirst("lastName"));
        String phoneInput = trim(params.getFirst("phone"));
        session.setAuthNote(N_FIRST, first);
        session.setAuthNote(N_LAST, last);
        session.setAuthNote(N_PHONE_INPUT, phoneInput);

        if (first.isEmpty() || last.isEmpty() || first.length() > MAX_NAME_LENGTH || last.length() > MAX_NAME_LENGTH) {
            context.challenge(page(context, STEP_IDENTITY, "regMissingName"));
            return;
        }
        String phone = SmsGateway.normalize(phoneInput);
        if (phone == null) {
            context.challenge(page(context, STEP_IDENTITY, "phoneNumberInvalid"));
            return;
        }
        // Le CAPTCHA passe AVANT tout envoi de SMS : c'est lui qui protège la facture SMS contre les robots.
        if (!"true".equals(session.getAuthNote(N_CAPTCHA))) {
            Recaptcha captcha = Recaptcha.from(config(context));
            if (captcha != null) {
                String token = params.getFirst(Recaptcha.RESPONSE_PARAM);
                if (token == null || token.isBlank()) {
                    context.challenge(page(context, STEP_IDENTITY, "regCaptchaRequired"));
                    return;
                }
                if (!captcha.verify(token, context.getConnection().getRemoteAddr())) {
                    context.challenge(page(context, STEP_IDENTITY, "regCaptchaFailed"));
                    return;
                }
            }
            session.setAuthNote(N_CAPTCHA, "true");
        }
        if (phoneTaken(context, phone)) {
            context.challenge(page(context, STEP_IDENTITY, "smsOtpPhoneTaken"));
            return;
        }

        if (!phone.equals(session.getAuthNote(N_PHONE))) {
            clearCode(session); // nouveau numéro : l'ancien code ne vaut plus (le compteur d'envois, lui, est conservé)
            session.removeAuthNote(N_PHONE_OK);
            session.setAuthNote(N_PHONE, phone);
        }
        session.setAuthNote(N_STEP, STEP_OTP);
        // Retour sur l'étape 1 sans changer de numéro : un code encore valide n'est pas renvoyé.
        if (session.getAuthNote(N_OTP_HASH) != null && !expired(session)) {
            context.challenge(page(context, STEP_OTP, null));
            return;
        }
        sendCode(context, phone, null);
    }

    // ---------------------------------------------------------------- Étape 2 : code SMS

    private void otp(AuthenticationFlowContext context, MultivaluedMap<String, String> params) {
        AuthenticationSessionModel session = context.getAuthenticationSession();
        String phone = session.getAuthNote(N_PHONE);
        if (params.containsKey("back") || phone == null) {
            session.setAuthNote(N_STEP, STEP_IDENTITY);
            context.challenge(page(context, STEP_IDENTITY, null));
            return;
        }
        if (params.containsKey("resend")) {
            sendCode(context, phone, null);
            return;
        }
        if (session.getAuthNote(N_OTP_HASH) == null || expired(session)) {
            sendCode(context, phone, "smsOtpExpired");
            return;
        }
        int attempts = intNote(session, N_OTP_ATTEMPTS);
        if (attempts >= MAX_ATTEMPTS) {
            clearCode(session);
            sendCode(context, phone, "smsOtpTooManyAttempts");
            return;
        }
        String code = trim(params.getFirst("code"));
        String received = SmsOtpRequiredAction.hash(session.getAuthNote(N_OTP_SALT), session.getParentSession().getId(), phone, code);
        if (!MessageDigest.isEqual(session.getAuthNote(N_OTP_HASH).getBytes(StandardCharsets.UTF_8),
                received.getBytes(StandardCharsets.UTF_8))) {
            session.setAuthNote(N_OTP_ATTEMPTS, String.valueOf(attempts + 1));
            context.challenge(page(context, STEP_OTP, "smsOtpInvalid"));
            return;
        }
        clearCode(session);
        session.setAuthNote(N_PHONE_OK, phone);
        session.setAuthNote(N_STEP, STEP_ROLE);
        context.challenge(page(context, STEP_ROLE, null));
    }

    private void sendCode(AuthenticationFlowContext context, String phone, String message) {
        AuthenticationSessionModel session = context.getAuthenticationSession();
        long now = Instant.now().getEpochSecond();
        if (now - longNote(session, N_OTP_LAST_SEND) < RESEND_COOLDOWN_SECONDS && session.getAuthNote(N_OTP_HASH) != null) {
            context.challenge(page(context, STEP_OTP, "smsOtpCooldown"));
            return;
        }
        if (intNote(session, N_OTP_SENDS) >= MAX_SENDS) {
            context.challenge(page(context, STEP_OTP, "smsOtpTooManySends"));
            return;
        }
        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        byte[] saltBytes = new byte[16];
        RANDOM.nextBytes(saltBytes);
        String salt = HexFormat.of().formatHex(saltBytes);
        try {
            SmsGateway.send(phone, "AndeTukki : votre code de vérification est " + code
                    + ". Il expire dans " + (CODE_TTL_SECONDS / 60) + " min. Ne le communiquez à personne.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            context.challenge(page(context, STEP_OTP, "smsOtpSendFailed"));
            return;
        } catch (Exception ex) {
            LOG.warnf("REGISTRATION_SMS_FAILED phone=%s : %s", SmsOtpRequiredAction.mask(phone), ex.getMessage());
            context.challenge(page(context, STEP_OTP, "smsOtpSendFailed"));
            return;
        }
        session.setAuthNote(N_OTP_SALT, salt);
        session.setAuthNote(N_OTP_HASH, SmsOtpRequiredAction.hash(salt, session.getParentSession().getId(), phone, code));
        session.setAuthNote(N_OTP_EXPIRES, String.valueOf(now + CODE_TTL_SECONDS));
        session.setAuthNote(N_OTP_ATTEMPTS, "0");
        session.setAuthNote(N_OTP_LAST_SEND, String.valueOf(now));
        session.setAuthNote(N_OTP_SENDS, String.valueOf(intNote(session, N_OTP_SENDS) + 1));
        context.challenge(page(context, STEP_OTP, message));
    }

    // ---------------------------------------------------------------- Étape 3 : rôle

    private void role(AuthenticationFlowContext context, MultivaluedMap<String, String> params) {
        String role = trim(params.getFirst("role")).toUpperCase(Locale.ROOT);
        if (!ROLES.contains(role)) {
            context.challenge(page(context, STEP_ROLE, "regRoleRequired"));
            return;
        }
        AuthenticationSessionModel session = context.getAuthenticationSession();
        session.setAuthNote(N_ROLE, role);
        session.setAuthNote(N_STEP, STEP_ACCOUNT);
        context.challenge(page(context, STEP_ACCOUNT, null));
    }

    // ---------------------------------------------------------------- Étape 4 : e-mail, mot de passe, création

    private void account(AuthenticationFlowContext context, MultivaluedMap<String, String> params) {
        AuthenticationSessionModel session = context.getAuthenticationSession();
        if (params.containsKey("back")) {
            session.setAuthNote(N_STEP, STEP_ROLE);
            context.challenge(page(context, STEP_ROLE, null));
            return;
        }
        String phone = session.getAuthNote(N_PHONE_OK);
        if (phone == null || !phone.equals(session.getAuthNote(N_PHONE)) || session.getAuthNote(N_ROLE) == null) {
            session.setAuthNote(N_STEP, STEP_IDENTITY); // ne devrait pas arriver : on reprend au début plutôt que créer un compte incomplet
            context.challenge(page(context, STEP_IDENTITY, "regSessionReset"));
            return;
        }

        KeycloakSession kc = context.getSession();
        RealmModel realm = context.getRealm();
        String email = trim(params.getFirst("email")).toLowerCase(Locale.ROOT);
        String password = params.getFirst("password") == null ? "" : params.getFirst("password");
        String confirm = params.getFirst("password-confirm") == null ? "" : params.getFirst("password-confirm");

        if (!email.isEmpty() && !EMAIL.matcher(email).matches()) {
            context.challenge(accountPage(context, email, "invalidEmailMessage"));
            return;
        }
        if (!email.isEmpty() && !realm.isDuplicateEmailsAllowed() && kc.users().getUserByEmail(realm, email) != null) {
            context.challenge(accountPage(context, email, "emailExistsMessage"));
            return;
        }
        if (password.isEmpty()) {
            context.challenge(accountPage(context, email, "missingPasswordMessage"));
            return;
        }
        if (!password.equals(confirm)) {
            context.challenge(accountPage(context, email, "notMatchPasswordMessage"));
            return;
        }
        // Le nom d'utilisateur est le numéro (sans « + ») : on se connecte avec son téléphone, l'e-mail est facultatif.
        String username = phone.substring(1);
        PolicyError policy = kc.getProvider(PasswordPolicyManagerProvider.class).validate(username, password);
        if (policy != null) {
            LoginFormsProvider form = context.form();
            context.challenge(fill(context, form, STEP_ACCOUNT).setAttribute("regEmail", email)
                    .setError(policy.getMessage(), policy.getParameters()).createForm(FORM));
            return;
        }
        if (phoneTaken(context, phone) || kc.users().getUserByUsername(realm, username) != null) {
            session.setAuthNote(N_STEP, STEP_IDENTITY); // pris entre-temps par un autre compte
            context.challenge(page(context, STEP_IDENTITY, "smsOtpPhoneTaken"));
            return;
        }

        UserModel user = kc.users().addUser(realm, username);
        user.setEnabled(true);
        user.setFirstName(session.getAuthNote(N_FIRST));
        user.setLastName(session.getAuthNote(N_LAST));
        if (!email.isEmpty()) {
            user.setEmail(email);
            user.setEmailVerified(false);
        }
        user.setSingleAttribute(SmsOtpRequiredAction.ATTR_PHONE, phone);
        user.setSingleAttribute(SmsOtpRequiredAction.ATTR_VERIFIED, "true");
        user.setSingleAttribute(SmsOtpRequiredAction.ATTR_VERIFIED_NUMBER, phone);
        user.setSingleAttribute(ATTR_ACCOUNT_TYPE, session.getAuthNote(N_ROLE));
        user.removeRequiredAction(SmsOtpRequiredAction.ID); // numéro déjà vérifié à l'étape 2
        user.credentialManager().updateCredential(UserCredentialModel.password(password, false));

        context.setUser(user);
        context.getEvent().event(EventType.REGISTER).user(user)
                .detail(Details.USERNAME, username)
                .detail(Details.REGISTER_METHOD, "progressive")
                .detail(ATTR_ACCOUNT_TYPE, session.getAuthNote(N_ROLE));
        if (!email.isEmpty()) {
            context.getEvent().detail(Details.EMAIL, email);
        }
        context.getEvent().success();
        context.newEvent().event(EventType.LOGIN);
        context.getEvent().client(session.getClient().getClientId())
                .detail(Details.REDIRECT_URI, session.getRedirectUri())
                .detail(Details.AUTH_METHOD, session.getProtocol())
                .user(user);

        LOG.infof("USER_REGISTERED_PROGRESSIVE user=%s accountType=%s", user.getId(), session.getAuthNote(N_ROLE));
        for (String note : List.of(N_STEP, N_FIRST, N_LAST, N_PHONE_INPUT, N_PHONE, N_PHONE_OK, N_ROLE, N_CAPTCHA,
                N_OTP_SENDS, N_OTP_LAST_SEND)) {
            session.removeAuthNote(note);
        }
        clearCode(session);
        context.success();
    }

    // ---------------------------------------------------------------- Affichage

    private Response page(AuthenticationFlowContext context, String step, String errorKey) {
        LoginFormsProvider form = fill(context, context.form(), step);
        if (errorKey != null) {
            form.setError(errorKey);
        }
        return form.createForm(FORM);
    }

    private Response accountPage(AuthenticationFlowContext context, String email, String errorKey) {
        return fill(context, context.form(), STEP_ACCOUNT).setAttribute("regEmail", email).setError(errorKey).createForm(FORM);
    }

    private LoginFormsProvider fill(AuthenticationFlowContext context, LoginFormsProvider form, String step) {
        AuthenticationSessionModel session = context.getAuthenticationSession();
        String phone = session.getAuthNote(N_PHONE);
        form.setAttribute("regStep", step)
                .setAttribute("regStepIndex", STEPS.indexOf(step))
                .setAttribute("regFirstName", value(session.getAuthNote(N_FIRST)))
                .setAttribute("regLastName", value(session.getAuthNote(N_LAST)))
                .setAttribute("regPhone", value(session.getAuthNote(N_PHONE_INPUT)))
                .setAttribute("regPhoneMasked", phone == null ? "" : SmsOtpRequiredAction.mask(phone))
                .setAttribute("regRole", value(session.getAuthNote(N_ROLE)))
                .setAttribute("regEmail", "");
        if (STEP_IDENTITY.equals(step) && !"true".equals(session.getAuthNote(N_CAPTCHA))) {
            Recaptcha captcha = Recaptcha.from(config(context));
            if (captcha != null) {
                String lang = context.getSession().getContext().resolveLocale(null).toLanguageTag();
                form.setAttribute("recaptchaSiteKey", captcha.siteKey()).setAttribute("recaptchaScript", captcha.scriptUrl(lang));
            }
        }
        return form;
    }

    // ---------------------------------------------------------------- Outils

    /** Un numéro vérifié ne peut appartenir qu'à un seul compte : il sert d'identifiant de connexion. */
    private static boolean phoneTaken(AuthenticationFlowContext context, String phone) {
        return context.getSession().users()
                .searchForUserByUserAttributeStream(context.getRealm(), SmsOtpRequiredAction.ATTR_VERIFIED_NUMBER, phone)
                .findAny().isPresent();
    }

    private static java.util.Map<String, String> config(AuthenticationFlowContext context) {
        return context.getAuthenticatorConfig() == null ? null : context.getAuthenticatorConfig().getConfig();
    }

    private static String step(AuthenticationSessionModel session) {
        String step = session.getAuthNote(N_STEP);
        return step == null || !STEPS.contains(step) ? STEP_IDENTITY : step;
    }

    private static boolean expired(AuthenticationSessionModel session) {
        return Instant.now().getEpochSecond() > longNote(session, N_OTP_EXPIRES);
    }

    private static void clearCode(AuthenticationSessionModel session) {
        for (String key : new String[] {N_OTP_HASH, N_OTP_SALT, N_OTP_EXPIRES, N_OTP_ATTEMPTS}) {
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

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String value(String value) {
        return value == null ? "" : value;
    }

    @Override
    public boolean requiresUser() {
        return false;
    }

    @Override
    public boolean configuredFor(KeycloakSession session, RealmModel realm, UserModel user) {
        return true;
    }

    @Override
    public void setRequiredActions(KeycloakSession session, RealmModel realm, UserModel user) {
    }

    @Override
    public void close() {
    }
}
