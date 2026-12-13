package sn.diafoune.allo_dakar.security.securityConfig;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Le backend accepte plusieurs adresses Keycloak pour « iss » (web, émulateur, téléphone, production). */
class JwtDecoderConfigTest {

    private static final String WEB = "http://localhost:8081/realms/allo-dakar";
    private static final String EMULATOR = "http://10.0.2.2:8081/realms/allo-dakar";

    private static Jwt tokenFrom(String issuer) {
        Jwt.Builder builder = Jwt.withTokenValue("t").header("alg", "none")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60)).subject("u");
        if (issuer != null) {
            builder.claim("iss", issuer);
        }
        return builder.build();
    }

    private static OAuth2TokenValidator<Jwt> validator(String... allowed) {
        return JwtDecoderConfig.issuerValidator(List.of(allowed));
    }

    @Test
    void accepteChacunDesEmetteursAutorises() {
        OAuth2TokenValidator<Jwt> v = validator(EMULATOR, WEB);
        assertThat(v.validate(tokenFrom(WEB)).hasErrors()).isFalse();
        assertThat(v.validate(tokenFrom(EMULATOR)).hasErrors()).isFalse();
    }

    @Test
    void refuseUnEmetteurInconnuOuAbsent() {
        OAuth2TokenValidator<Jwt> v = validator(EMULATOR, WEB);
        assertThat(v.validate(tokenFrom("http://pirate.example/realms/allo-dakar")).hasErrors()).isTrue();
        assertThat(v.validate(tokenFrom(null)).hasErrors()).isTrue();
    }

    @Test
    void ignoreLeSlashFinalEtLesEntreesVides() {
        OAuth2TokenValidator<Jwt> v = validator(WEB + "/", " ", "");
        assertThat(v.validate(tokenFrom(WEB)).hasErrors()).isFalse();
        assertThat(v.validate(tokenFrom(WEB + "/")).hasErrors()).isFalse();
        assertThat(v.validate(tokenFrom(EMULATOR)).hasErrors()).isTrue();
    }

    @Test
    void sansListeIlNyAPasDeControleDEmetteur() {
        assertThat(validator().validate(tokenFrom("n-importe-quoi")).hasErrors()).isFalse();
    }
}
