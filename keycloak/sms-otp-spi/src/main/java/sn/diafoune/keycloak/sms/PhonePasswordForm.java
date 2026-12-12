package sn.diafoune.keycloak.sms;

import jakarta.ws.rs.core.MultivaluedMap;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.authentication.authenticators.browser.UsernamePasswordForm;
import org.keycloak.events.Details;
import org.keycloak.models.UserModel;
import org.keycloak.services.managers.AuthenticationManager;

import java.util.List;

/**
 * Formulaire de connexion « identifiant + mot de passe » qui accepte aussi le numéro de téléphone.
 *
 * <p>Si le champ saisi ressemble à un numéro (pas de « @ » et normalisable : « 77 123 45 67 », « +221 77… »,
 * « 00221… »), le compte est recherché par son numéro VÉRIFIÉ (attribut « phoneVerifiedNumber », renseigné par
 * {@link SmsOtpRequiredAction}). Sinon le comportement standard de Keycloak s'applique (e-mail / nom d'utilisateur).
 * Le contrôle du mot de passe, le blocage anti-force-brute, les événements et les messages d'erreur sont ceux de
 * Keycloak : on ne les réimplémente pas.
 */
public class PhonePasswordForm extends UsernamePasswordForm {

    @Override
    public boolean validateUserAndPassword(AuthenticationFlowContext context, MultivaluedMap<String, String> inputData) {
        String typed = inputData.getFirst(AuthenticationManager.FORM_USERNAME);
        String phone = (typed == null || typed.contains("@")) ? null : SmsGateway.normalize(typed.trim());
        if (phone == null) {
            return super.validateUserAndPassword(context, inputData);
        }

        context.clearUser();
        context.getEvent().detail(Details.USERNAME, typed.trim());
        context.getAuthenticationSession().setAuthNote(ATTEMPTED_USERNAME, typed.trim());

        List<UserModel> matches = context.getSession().users()
                .searchForUserByUserAttributeStream(context.getRealm(), SmsOtpRequiredAction.ATTR_VERIFIED_NUMBER, phone)
                .toList();
        if (matches.size() != 1) {
            // Inconnu (ou ambigu) : même message générique que pour un e-mail inconnu, pour ne rien révéler.
            testInvalidUser(context, null);
            return false;
        }

        UserModel user = matches.get(0);
        context.getEvent().user(user);
        context.setUser(user);
        return validatePassword(context, user, inputData, true);
    }
}
