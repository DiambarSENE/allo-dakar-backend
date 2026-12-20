package sn.diafoune.keycloak.sms;

import org.keycloak.Config;
import org.keycloak.authentication.Authenticator;
import org.keycloak.authentication.AuthenticatorFactory;
import org.keycloak.models.AuthenticationExecutionModel;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.provider.ProviderConfigProperty;

import java.util.List;

/**
 * Enregistre l'étape « AndeTukki — inscription progressive ». À placer seule (Required) dans un nouveau flux lié comme
 * « Registration flow » (voir KEYCLOAK-2FA.md). L'engrenage permet de saisir les clés reCAPTCHA v2.
 */
public class ProgressiveRegistrationFactory implements AuthenticatorFactory {

    static final String ID = "allo-dakar-progressive-registration";

    private static final AuthenticationExecutionModel.Requirement[] REQUIREMENTS = {
            AuthenticationExecutionModel.Requirement.REQUIRED,
            AuthenticationExecutionModel.Requirement.DISABLED
    };

    private static final ProgressiveRegistration SINGLETON = new ProgressiveRegistration();

    @Override
    public String getId() {
        return ID;
    }

    @Override
    public String getDisplayType() {
        return "AndeTukki — inscription progressive (identité, SMS, rôle, mot de passe)";
    }

    @Override
    public String getReferenceCategory() {
        return null;
    }

    @Override
    public boolean isConfigurable() {
        return true;
    }

    @Override
    public AuthenticationExecutionModel.Requirement[] getRequirementChoices() {
        return REQUIREMENTS;
    }

    @Override
    public boolean isUserSetupAllowed() {
        return false;
    }

    @Override
    public String getHelpText() {
        return "Inscription en 4 étapes : nom, prénom et téléphone ; code SMS ; passager ou conducteur ; e-mail facultatif et mot de passe.";
    }

    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        ProviderConfigProperty siteKey = property(Recaptcha.CFG_SITE_KEY, "reCAPTCHA v2 — clé de site",
                "Clé publique « Je ne suis pas un robot ». Vide : variable RECAPTCHA_SITE_KEY, sinon CAPTCHA désactivé.",
                ProviderConfigProperty.STRING_TYPE);
        ProviderConfigProperty secret = property(Recaptcha.CFG_SECRET, "reCAPTCHA v2 — clé secrète",
                "Clé secrète associée. Vide : variable RECAPTCHA_SECRET.", ProviderConfigProperty.PASSWORD);
        secret.setSecret(true);
        ProviderConfigProperty useNet = property(Recaptcha.CFG_USE_NET, "Utiliser recaptcha.net",
                "Charge le CAPTCHA depuis www.recaptcha.net au lieu de www.google.com (l'en-tête CSP doit autoriser ce domaine).",
                ProviderConfigProperty.BOOLEAN_TYPE);
        useNet.setDefaultValue("false");
        return List.of(siteKey, secret, useNet);
    }

    private static ProviderConfigProperty property(String name, String label, String help, String type) {
        ProviderConfigProperty p = new ProviderConfigProperty();
        p.setName(name);
        p.setLabel(label);
        p.setHelpText(help);
        p.setType(type);
        return p;
    }

    @Override
    public Authenticator create(KeycloakSession session) {
        return SINGLETON;
    }

    @Override
    public void init(Config.Scope config) {
    }

    @Override
    public void postInit(KeycloakSessionFactory factory) {
    }

    @Override
    public void close() {
    }
}
