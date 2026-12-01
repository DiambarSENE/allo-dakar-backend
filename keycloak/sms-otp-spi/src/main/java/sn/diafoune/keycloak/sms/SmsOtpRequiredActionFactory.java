package sn.diafoune.keycloak.sms;

import org.keycloak.Config;
import org.keycloak.authentication.RequiredActionFactory;
import org.keycloak.authentication.RequiredActionProvider;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;

/**
 * Enregistre l'action requise « Vérifier le téléphone (SMS) ». À activer dans la console :
 * Authentication → Required actions → « Allo Dakar — vérification du téléphone par SMS » → Enabled + Set as default action.
 */
public class SmsOtpRequiredActionFactory implements RequiredActionFactory {

    @Override
    public String getId() {
        return SmsOtpRequiredAction.ID;
    }

    @Override
    public String getDisplayText() {
        return "Allo Dakar — vérification du téléphone par SMS";
    }

    @Override
    public RequiredActionProvider create(KeycloakSession session) {
        return new SmsOtpRequiredAction();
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
