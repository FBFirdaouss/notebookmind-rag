package com.notebookmind.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Parametres de signature et de duree de vie des jetons JWT.
 *
 * <p>{@code secret} doit contenir une cle HMAC encodee en Base64 (au moins 32 octets apres
 * decodage). Le service refuse de demarrer si la cle est absente ou trop courte : aucune
 * valeur par defaut n'est fournie dans le code.</p>
 */
@ConfigurationProperties(prefix = "app.security.jwt")
@Validated
public record JwtProperties(
        @NotBlank String issuer,
        @NotNull Duration accessTokenTtl,
        @NotNull Duration refreshTokenTtl,
        @NotBlank String secret
) {
}
