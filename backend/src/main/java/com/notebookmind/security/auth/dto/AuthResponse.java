package com.notebookmind.security.auth.dto;

import com.notebookmind.user.UserResponse;

import java.time.Instant;

/**
 * Reponse d'authentification : paire de jetons + profil public.
 */
public record AuthResponse(
        String tokenType,
        String accessToken,
        Instant accessTokenExpiresAt,
        String refreshToken,
        Instant refreshTokenExpiresAt,
        UserResponse user
) {
    public static final String BEARER = "Bearer";

    public static AuthResponse bearer(String accessToken,
                                      Instant accessTokenExpiresAt,
                                      String refreshToken,
                                      Instant refreshTokenExpiresAt,
                                      UserResponse user) {
        return new AuthResponse(
                BEARER,
                accessToken,
                accessTokenExpiresAt,
                refreshToken,
                refreshTokenExpiresAt,
                user);
    }
}
