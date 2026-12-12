package com.notebookmind.security.auth;

import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ConflictException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.util.Hashing;
import com.notebookmind.security.JwtService;
import com.notebookmind.security.auth.dto.AuthResponse;
import com.notebookmind.security.auth.dto.LoginRequest;
import com.notebookmind.security.auth.dto.RegisterRequest;
import com.notebookmind.user.User;
import com.notebookmind.user.UserRepository;
import com.notebookmind.user.UserResponse;
import com.notebookmind.user.UserRole;
import com.notebookmind.user.UserStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Inscription, connexion, rafraichissement et deconnexion.
 *
 * <p>Le refresh token est opaque et tourne a chaque utilisation. La reutilisation d'un token
 * deja revoque est traitee comme un vol : toutes les sessions de l'utilisateur sont revoquees.</p>
 */
@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int REFRESH_TOKEN_BYTES = 32;

    private final UserRepository userRepository;
    private final RefreshTokenStore refreshTokenStore;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final Clock clock;

    /**
     * Hash factice utilise lorsqu'aucun compte ne correspond a l'email : le calcul BCrypt est
     * effectue malgre tout, ce qui evite de reveler l'existence d'un compte par le temps de reponse.
     */
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository,
                       RefreshTokenStore refreshTokenStore,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenStore = refreshTokenStore;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode("notebookmind-dummy-" + UUID.randomUUID());
    }

    public AuthResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException(ErrorCode.EMAIL_ALREADY_USED, "An account already exists with this email.");
        }

        User user = new User(
                email,
                passwordEncoder.encode(request.password()),
                request.displayName().trim(),
                UserRole.STUDENT,
                UserStatus.ACTIVE);
        try {
            user = userRepository.save(user);
        } catch (DuplicateKeyException exception) {
            throw new ConflictException(ErrorCode.EMAIL_ALREADY_USED, "An account already exists with this email.");
        }
        return issueTokens(user);
    }

    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmail(normalizeEmail(request.email())).orElse(null);

        String passwordHash = user != null ? user.getPasswordHash() : dummyPasswordHash;
        boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHash);
        if (user == null || !passwordMatches || !user.isActive()) {
            throw invalidCredentials();
        }
        return issueTokens(user);
    }

    public AuthResponse refresh(String rawRefreshToken) {
        Instant now = clock.instant();
        String tokenHash = Hashing.sha256(rawRefreshToken);

        RefreshToken existing = refreshTokenStore.findByHash(tokenHash)
                .orElseThrow(AuthService::invalidRefreshToken);

        if (existing.getRevokedAt() != null) {
            // Token deja consomme : probable vol ou rejeu. On coupe toutes les sessions.
            refreshTokenStore.revokeAllActive(existing.getUserId(), now);
            throw invalidRefreshToken();
        }
        if (!existing.getExpiresAt().isAfter(now)) {
            throw new AppException(ErrorCode.TOKEN_EXPIRED, "The refresh token has expired. Please sign in again.");
        }

        RefreshToken revoked = refreshTokenStore.revokeIfActive(tokenHash, now)
                .orElseThrow(AuthService::invalidRefreshToken);

        User user = userRepository.findById(revoked.getUserId())
                .orElseThrow(AuthService::invalidRefreshToken);
        if (!user.isActive()) {
            refreshTokenStore.revokeAllActive(user.getId(), now);
            throw invalidRefreshToken();
        }
        return issueTokens(user);
    }

    /**
     * Revoque le token fourni. Operation idempotente : un token inconnu ne produit pas d'erreur
     * afin de ne pas exposer l'existence d'une session.
     */
    public void logout(String rawRefreshToken) {
        refreshTokenStore.revokeIfActive(Hashing.sha256(rawRefreshToken), clock.instant());
    }

    private AuthResponse issueTokens(User user) {
        Instant now = clock.instant();
        JwtService.IssuedAccessToken accessToken = jwtService.issueAccessToken(user);

        String rawRefreshToken = generateRefreshToken();
        Instant refreshExpiresAt = now.plus(jwtService.refreshTokenTtl());
        refreshTokenStore.save(new RefreshToken(
                Objects.requireNonNull(user.getId(), "L'utilisateur doit etre persiste avant l'emission des jetons"),
                Hashing.sha256(rawRefreshToken),
                refreshExpiresAt));

        return AuthResponse.bearer(
                accessToken.token(),
                accessToken.expiresAt(),
                rawRefreshToken,
                refreshExpiresAt,
                UserResponse.from(user));
    }

    private static String generateRefreshToken() {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static AppException invalidCredentials() {
        return new AppException(ErrorCode.INVALID_CREDENTIALS, "Incorrect email or password.");
    }

    private static AppException invalidRefreshToken() {
        return new AppException(ErrorCode.TOKEN_INVALID, "Invalid or already used refresh token.");
    }
}
