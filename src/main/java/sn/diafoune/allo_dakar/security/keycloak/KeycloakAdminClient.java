package sn.diafoune.allo_dakar.security.keycloak;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Intégration minimale avec l'API Admin de Keycloak (RestClient — pas de SDK admin-client, pour
 * éviter une dépendance de plus dont les versions doivent suivre Keycloak de près).
 *
 * En architecture "frontend direct" (voir Phase 1 / échange sur la sécurité), ce backend
 * n'authentifie plus jamais un utilisateur final : Keycloak gère entièrement inscription,
 * connexion, refresh et mot de passe oublié via son propre flux (Authorization Code + PKCE, côté
 * client web/mobile). Le SEUL besoin résiduel côté backend est de pouvoir désactiver un compte
 * Keycloak quand un ADMIN suspend l'utilisateur correspondant côté métier (règle §48-7) — sans
 * cela, un utilisateur suspendu dans notre base pourrait quand même obtenir un nouveau token
 * auprès de Keycloak, puisque l'authentification ne passe plus par nous.
 *
 * Le token admin est redemandé à chaque appel plutôt que mis en cache — plus simple et largement
 * suffisant au faible volume d'appels d'administration.
 */
@Component
@RequiredArgsConstructor
public class KeycloakAdminClient {

    private static final Logger log = LoggerFactory.getLogger(KeycloakAdminClient.class);

    private final KeycloakProperties properties;
    private final RestClient restClient = RestClient.create();

    /** Active/désactive le compte Keycloak — bloque immédiatement toute nouvelle authentification. */
    public void setEnabled(String keycloakUserId, boolean enabled) {
        if (keycloakUserId == null) {
            log.warn("Impossible de synchroniser enabled={} avec Keycloak : keycloakUserId absent", enabled);
            return;
        }
        String adminToken = fetchAdminToken();
        try {
            restClient.put()
                    .uri(base() + "/admin/realms/{realm}/users/{id}", properties.realm(), keycloakUserId)
                    .headers(h -> h.setBearerAuth(adminToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("enabled", enabled))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            log.error("Échec de mise à jour du statut enabled={} pour le compte Keycloak {} : {}",
                    enabled, keycloakUserId, ex.getMessage());
            throw new KeycloakIntegrationException("Impossible de mettre à jour le statut du compte Keycloak");
        }
    }

    /**
     * Supprime définitivement le compte Keycloak (nom, e-mail, téléphone, mot de passe). Un compte déjà
     * absent (404) est considéré comme supprimé.
     */
    public void deleteUser(String keycloakUserId) {
        if (keycloakUserId == null) {
            return;
        }
        String adminToken = fetchAdminToken();
        try {
            restClient.delete()
                    .uri(base() + "/admin/realms/{realm}/users/{id}", properties.realm(), keycloakUserId)
                    .headers(h -> h.setBearerAuth(adminToken))
                    .retrieve()
                    .toBodilessEntity();
        } catch (org.springframework.web.client.HttpClientErrorException.NotFound ex) {
            log.info("Compte Keycloak {} déjà supprimé", keycloakUserId);
        } catch (RestClientResponseException ex) {
            log.error("Échec de suppression du compte Keycloak {} : {}", keycloakUserId, ex.getMessage());
            throw new KeycloakIntegrationException("Impossible de supprimer le compte dans Keycloak");
        }
    }

    /**
     * Aligne les rôles de REALM d'un compte Keycloak sur {@code desired}, en ne touchant qu'aux
     * rôles {@code managed} (les rôles techniques comme offline_access/uma_authorization restent
     * intacts). Keycloak est la source de vérité des rôles : le backend resynchronise ses rôles
     * locaux depuis le token à chaque requête, donc un changement doit être fait ICI pour durer.
     * Prérequis : le service account doit avoir "manage-users" ET "view-realm" (realm-management).
     */
    public void syncRealmRoles(String keycloakUserId, Set<String> desired, Set<String> managed) {
        if (keycloakUserId == null) {
            throw new KeycloakIntegrationException("Compte Keycloak introuvable pour cet utilisateur");
        }
        String adminToken = fetchAdminToken();
        String mappingUri = base() + "/admin/realms/{realm}/users/{id}/role-mappings/realm";
        try {
            List<Map<String, Object>> current = restClient.get()
                    .uri(mappingUri, properties.realm(), keycloakUserId)
                    .headers(h -> h.setBearerAuth(adminToken))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});
            List<Map<String, Object>> currentRoles = current == null ? List.of() : current;
            Set<String> currentNames = new java.util.HashSet<>();
            currentRoles.forEach(r -> currentNames.add(String.valueOf(r.get("name"))));

            List<Map<String, Object>> toRemove = currentRoles.stream()
                    .filter(r -> managed.contains(String.valueOf(r.get("name"))))
                    .filter(r -> !desired.contains(String.valueOf(r.get("name"))))
                    .toList();

            List<Map<String, Object>> toAdd = new ArrayList<>();
            for (String name : desired) {
                if (currentNames.contains(name)) continue;
                Map<String, Object> representation = restClient.get()
                        .uri(base() + "/admin/realms/{realm}/roles/{name}", properties.realm(), name)
                        .headers(h -> h.setBearerAuth(adminToken))
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
                if (representation != null) toAdd.add(representation);
            }

            if (!toAdd.isEmpty()) {
                restClient.post()
                        .uri(mappingUri, properties.realm(), keycloakUserId)
                        .headers(h -> h.setBearerAuth(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(toAdd)
                        .retrieve()
                        .toBodilessEntity();
            }
            if (!toRemove.isEmpty()) {
                restClient.method(HttpMethod.DELETE)
                        .uri(mappingUri, properties.realm(), keycloakUserId)
                        .headers(h -> h.setBearerAuth(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(toRemove)
                        .retrieve()
                        .toBodilessEntity();
            }
        } catch (RestClientResponseException ex) {
            log.error("Échec de synchronisation des rôles Keycloak pour {} : {} {}",
                    keycloakUserId, ex.getStatusCode(), ex.getResponseBodyAsString());
            String hint = ex.getStatusCode().value() == 403
                    ? " (le compte de service Keycloak doit avoir les rôles manage-users et view-realm)" : "";
            throw new KeycloakIntegrationException("Impossible de mettre à jour les rôles dans Keycloak" + hint);
        }
    }

    /**
     * URL de base de Keycloak, intégrée au gabarit d'URI et non passée comme variable : une variable
     * est encodée par Spring ("http://" devient "http%3A%2F%2F"), ce qui donne "URI with undefined scheme".
     */
    private String base() {
        String url = properties.serverUrl();
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private String fetchAdminToken() {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", properties.adminClientId());
        form.add("client_secret", properties.adminClientSecret());

        try {
            KeycloakTokenResponse response = restClient.post()
                    .uri(base() + "/realms/{realm}/protocol/openid-connect/token", properties.realm())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(KeycloakTokenResponse.class);
            if (response == null) {
                throw new KeycloakIntegrationException("Réponse vide de Keycloak lors de l'authentification admin");
            }
            return response.accessToken();
        } catch (RestClientResponseException ex) {
            log.error("Échec d'authentification du client admin Keycloak : {} {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new KeycloakIntegrationException("Impossible de s'authentifier auprès de Keycloak (client admin)");
        }
    }
}
