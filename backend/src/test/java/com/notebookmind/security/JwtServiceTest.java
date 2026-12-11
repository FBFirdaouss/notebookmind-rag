package com.notebookmind.security;

import com.notebookmind.user.User;
import com.notebookmind.user.UserRole;
import com.notebookmind.user.UserStatus;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void shouldIssueAndParseAccessToken() {
        JwtService service = service(Duration.ofMinutes(15), "notebookmind-test");
        User user = user("user-1", "etudiant@test.local", "Etudiant Test");

        JwtService.IssuedAccessToken issued = service.issueAccessToken(user);
        AuthenticatedUser principal = service.parseAccessToken(issued.token());

        assertThat(principal.id()).isEqualTo("user-1");
        assertThat(principal.email()).isEqualTo("etudiant@test.local");
        assertThat(principal.displayName()).isEqualTo("Etudiant Test");
        assertThat(principal.role()).isEqualTo(UserRole.STUDENT);
        assertThat(issued.expiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(principal.authorities()).extracting("authority").containsExactly("ROLE_STUDENT");
    }

    @Test
    void shouldRejectExpiredToken() {
        JwtService service = service(Duration.ofSeconds(-5), "notebookmind-test");
        String token = service.issueAccessToken(user("user-1", "etudiant@test.local", "Etudiant")).token();

        assertThatThrownBy(() -> service.parseAccessToken(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void shouldRejectTokenFromAnotherIssuer() {
        JwtService issuer = service(Duration.ofMinutes(15), "notebookmind-test");
        JwtService verifier = service(Duration.ofMinutes(15), "autre-emetteur");
        String token = issuer.issueAccessToken(user("user-1", "etudiant@test.local", "Etudiant")).token();

        assertThatThrownBy(() -> verifier.parseAccessToken(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void shouldRejectSecretShorterThan32Bytes() {
        JwtProperties properties = new JwtProperties(
                "notebookmind-test",
                Duration.ofMinutes(15),
                Duration.ofDays(7),
                "c2hvcnQ=");

        assertThatThrownBy(() -> new JwtService(properties, CLOCK))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("trop court");
    }

    private static JwtService service(Duration accessTtl, String issuer) {
        return new JwtService(
                new JwtProperties(issuer, accessTtl, Duration.ofDays(7), SECRET),
                CLOCK);
    }

    private static User user(String id, String email, String displayName) {
        User user = new User(email, "hash", displayName, UserRole.STUDENT, UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
