package com.notebookmind.user;

import java.time.Instant;

/**
 * Representation publique d'un compte. Ne contient jamais le hash du mot de passe.
 */
public record UserResponse(
        String id,
        String email,
        String displayName,
        UserRole role,
        Instant createdAt
) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                user.getCreatedAt());
    }
}
