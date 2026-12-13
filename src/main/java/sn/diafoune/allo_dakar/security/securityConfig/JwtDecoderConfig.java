package sn.diafoune.allo_dakar.security.securityConfig;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Validation des jetons Keycloak avec plusieurs émetteurs (« iss ») acceptés.
 *
 * Keycloak écrit dans le jeton l'adresse par laquelle le CLIENT l'a joint : le site web passe par
 * http://localhost:8081, l'émulateur Android par http://10.0.2.2:8081, un téléphone par l'adresse du
 * réseau local, la production par son domaine https. Spring Boot n'accepte qu'un seul émetteur
 * (spring.security.oauth2.resourceserver.jwt.issuer-uri), ce qui renvoyait « Authentification requise »
 * (401) à tous les clients sauf un.
 *
 * Ici, la signature est toujours vérifiée avec les clés du même realm (jwk-set-uri, ou à défaut
 * issuer-uri + /protocol/openid-connect/certs) ; seule la liste des adresses acceptées pour « iss » s'élargit :
 * issuer-uri, plus app.security.allowed-issuers (variable APP_SECURITY_ALLOWED_ISSUERS, séparées par des
 * virgules). En production, n'y mettez que l'adresse https publique de Keycloak.
 */
@Configuration
public class JwtDecoderConfig {

    @Bean
    public JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri:}") String issuerUri,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri:}") String jwkSetUri,
            @Value("${app.security.allowed-issuers:}") List<String> extraIssuers) {
        String certs = jwkSetUri;
        if (certs == null || certs.isBlank()) {
            if (issuerUri == null || issuerUri.isBlank()) {
                throw new IllegalStateException("Configurez spring.security.oauth2.resourceserver.jwt.issuer-uri ou jwk-set-uri");
            }
            certs = stripTrailingSlash(issuerUri) + "/protocol/openid-connect/certs";
        }
        Set<String> allowed = new LinkedHashSet<>();
        if (issuerUri != null && !issuerUri.isBlank()) {
            allowed.add(issuerUri);
        }
        allowed.addAll(extraIssuers);

        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(certs).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), issuerValidator(allowed)));
        return decoder;
    }

    /** Accepte le jeton si son « iss » figure dans la liste ; liste vide = pas de contrôle d'émetteur. */
    static OAuth2TokenValidator<Jwt> issuerValidator(java.util.Collection<String> allowedIssuers) {
        Set<String> allowed = new LinkedHashSet<>();
        for (String issuer : allowedIssuers) {
            if (issuer != null && !issuer.isBlank()) {
                allowed.add(stripTrailingSlash(issuer.trim()));
            }
        }
        if (allowed.isEmpty()) {
            return jwt -> OAuth2TokenValidatorResult.success();
        }
        return jwt -> {
            String iss = jwt.getClaimAsString("iss");
            if (iss != null && allowed.contains(stripTrailingSlash(iss))) {
                return OAuth2TokenValidatorResult.success();
            }
            return OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "Émetteur du jeton non autorisé : " + iss, null));
        };
    }

    private static String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
