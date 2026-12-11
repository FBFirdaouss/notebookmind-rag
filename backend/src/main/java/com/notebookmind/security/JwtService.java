package com.notebookmind.security;

import com.notebookmind.user.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.io.DecodingException;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;

/**
 * Emission et verification des access tokens JWT.
 *
 * <p>Le refresh token n'est pas un JWT : c'est un secret opaque aleatoire, stocke hache en
 * base, ce qui permet sa revocation immediate. Seul l'access token (15 minutes) est signe.</p>
 */
@Service
public class JwtService {

    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_NAME = "name";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TYPE = "typ";
    private static final String TOKEN_TYPE_ACCESS = "access";

    private final SecretKey signingKey;
    private final String issuer;
    private final Duration accessTokenTtl;
    private final Duration refreshTokenTtl;
    private final Clock clock;

    public JwtService(JwtProperties properties, Clock clock) {
        this.signingKey = buildSigningKey(properties.secret());
        this.issuer = properties.issuer();
        this.accessTokenTtl = properties.accessTokenTtl();
        this.refreshTokenTtl = properties.refreshTokenTtl();
        this.clock = clock;
    }

    public IssuedAccessToken issueAccessToken(User user) {
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(accessTokenTtl);
        String token = Jwts.builder()
                .subject(user.getId())
                .issuer(issuer)
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_NAME, user.getDisplayName())
                .claim(CLAIM_ROLE, user.getRole().name())
                .claim(CLAIM_TYPE, TOKEN_TYPE_ACCESS)
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
        return new IssuedAccessToken(token, expiresAt);
    }

    /**
     * Verifie la signature, l'emetteur, l'expiration et le type du jeton.
     *
     * @throws io.jsonwebtoken.ExpiredJwtException si le jeton est expire
     * @throws JwtException                            si le jeton est invalide
     */
    public AuthenticatedUser parseAccessToken(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();

        String type = claims.get(CLAIM_TYPE, String.class);
        if (!TOKEN_TYPE_ACCESS.equals(type)) {
            throw new JwtException("Type de jeton inattendu");
        }
        String subject = claims.getSubject();
        String email = claims.get(CLAIM_EMAIL, String.class);
        String name = claims.get(CLAIM_NAME, String.class);
        String role = claims.get(CLAIM_ROLE, String.class);
        if (subject == null || email == null || role == null) {
            throw new JwtException("Jeton incomplet");
        }
        return new AuthenticatedUser(subject, email, name, com.notebookmind.user.UserRole.valueOf(role));
    }

    public Duration refreshTokenTtl() {
        return refreshTokenTtl;
    }

    public Duration accessTokenTtl() {
        return accessTokenTtl;
    }

    private static SecretKey buildSigningKey(String encodedSecret) {
        if (encodedSecret == null || encodedSecret.isBlank()) {
            throw new IllegalStateException(
                    "JWT_SECRET est absent. Definissez une cle Base64 d'au moins 32 octets.");
        }
        byte[] keyBytes;
        try {
            keyBytes = Decoders.BASE64.decode(encodedSecret);
        } catch (DecodingException | IllegalArgumentException exception) {
            throw new IllegalStateException("JWT_SECRET doit etre une valeur Base64 valide.", exception);
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET est trop court : 32 octets minimum apres decodage Base64.");
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public record IssuedAccessToken(String token, Instant expiresAt) {
    }
}
