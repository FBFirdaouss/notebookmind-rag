package com.notebookmind.security.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshRequest(
        @NotBlank(message = "Refresh token is required.")
        @Size(max = 512, message = "The refresh token is invalid.")
        String refreshToken
) {
}
