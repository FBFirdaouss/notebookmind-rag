package com.notebookmind.security.auth;

import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.security.JwtProperties;
import com.notebookmind.security.JwtService;
import com.notebookmind.security.auth.dto.AuthResponse;
import com.notebookmind.security.auth.dto.LoginRequest;
import com.notebookmind.security.auth.dto.RegisterRequest;
import com.notebookmind.user.User;
import com.notebookmind.user.UserRepository;
import com.notebookmind.user.UserRole;
import com.notebookmind.user.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AuthServiceTest {

    private static final String SECRET = "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private UserRepository userRepository;
    private RefreshTokenStore refreshTokenStore;
    private PasswordEncoder passwordEncoder;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        refreshTokenStore = mock(RefreshTokenStore.class);
        passwordEncoder = new BCryptPasswordEncoder(4);
        JwtService jwtService = new JwtService(
                new JwtProperties("notebookmind-test", Duration.ofMinutes(15), Duration.ofDays(7), SECRET),
                CLOCK);
        authService = new AuthService(userRepository, refreshTokenStore, passwordEncoder, jwtService, CLOCK);
    }

    @Test
    void shouldRegisterNewUserAndIssueTokens() {
        when(userRepository.existsByEmail("etudiant@test.local")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", "user-1");
            return saved;
        });

        AuthResponse response = authService.register(
                new RegisterRequest(" Etudiant@Test.Local ", "MotDePasse123", " Etudiant Test "));

        assertThat(response.user().email()).isEqualTo("etudiant@test.local");
        assertThat(response.user().displayName()).isEqualTo("Etudiant Test");
        assertThat(response.user().role()).isEqualTo(UserRole.STUDENT);
        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.tokenType()).isEqualTo("Bearer");
        verify(refreshTokenStore).save(any(RefreshToken.class));
    }

    @Test
    void shouldRejectDuplicateEmail() {
        when(userRepository.existsByEmail("etudiant@test.local")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("etudiant@test.local", "MotDePasse123", "Etudiant")))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.EMAIL_ALREADY_USED));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void shouldLoginWithValidCredentials() {
        User user = activeUser("user-1", "etudiant@test.local", "MotDePasse123");
        when(userRepository.findByEmail("etudiant@test.local")).thenReturn(Optional.of(user));

        AuthResponse response = authService.login(
                new LoginRequest("ETUDIANT@test.local", "MotDePasse123"));

        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.user().id()).isEqualTo("user-1");
    }

    @Test
    void shouldRejectWrongPasswordWithoutRevealingAccountState() {
        User user = activeUser("user-1", "etudiant@test.local", "MotDePasse123");
        when(userRepository.findByEmail("etudiant@test.local")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(
                new LoginRequest("etudiant@test.local", "MauvaisMotDePasse123")))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    }

    @Test
    void shouldRejectUnknownEmailWithSameError() {
        when(userRepository.findByEmail("inconnu@test.local")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(
                new LoginRequest("inconnu@test.local", "MotDePasse123")))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    }

    @Test
    void shouldRejectDisabledAccount() {
        User user = activeUser("user-1", "etudiant@test.local", "MotDePasse123");
        user.disable();
        when(userRepository.findByEmail("etudiant@test.local")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(
                new LoginRequest("etudiant@test.local", "MotDePasse123")))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.INVALID_CREDENTIALS));
    }

    @Test
    void shouldRotateRefreshToken() {
        User user = activeUser("user-1", "etudiant@test.local", "MotDePasse123");
        RefreshToken existing = new RefreshToken("user-1", "hash", NOW.plus(Duration.ofDays(1)));
        when(refreshTokenStore.findByHash(anyString())).thenReturn(Optional.of(existing));
        when(refreshTokenStore.revokeIfActive(anyString(), eq(NOW))).thenReturn(Optional.of(existing));
        when(userRepository.findById("user-1")).thenReturn(Optional.of(user));

        AuthResponse response = authService.refresh("ancien-refresh-token");

        assertThat(response.refreshToken()).isNotBlank();
        assertThat(response.refreshToken()).isNotEqualTo("ancien-refresh-token");
        verify(refreshTokenStore).save(any(RefreshToken.class));
    }

    @Test
    void shouldRevokeAllSessionsWhenRefreshTokenIsReused() {
        RefreshToken reused = new RefreshToken("user-1", "hash", NOW.plus(Duration.ofDays(1)));
        reused.revoke(NOW.minus(Duration.ofMinutes(5)));
        when(refreshTokenStore.findByHash(anyString())).thenReturn(Optional.of(reused));

        assertThatThrownBy(() -> authService.refresh("token-rejoue"))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.TOKEN_INVALID));

        verify(refreshTokenStore).revokeAllActive("user-1", NOW);
        verify(refreshTokenStore, never()).revokeIfActive(anyString(), any());
    }

    @Test
    void shouldRejectExpiredRefreshToken() {
        RefreshToken expired = new RefreshToken("user-1", "hash", NOW.minus(Duration.ofMinutes(1)));
        when(refreshTokenStore.findByHash(anyString())).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> authService.refresh("token-expire"))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.TOKEN_EXPIRED));
    }

    @Test
    void shouldRevokeTokenOnLogout() {
        authService.logout("refresh-token");

        verify(refreshTokenStore).revokeIfActive(anyString(), eq(NOW));
    }

    private User activeUser(String id, String email, String rawPassword) {
        User user = new User(email, passwordEncoder.encode(rawPassword), "Etudiant", UserRole.STUDENT,
                UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
