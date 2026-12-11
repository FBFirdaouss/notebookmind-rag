package com.notebookmind.security.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshRequest(
        @NotBlank(message = "Le refresh token est obligatoire.")
        @Size(max = 512, message = "Le refresh token est invalide.")
        String refreshToken
) {
}
