package com.notebookmind.security.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Demande d'inscription.
 */
public record RegisterRequest(
        @NotBlank(message = "Email is required.")
        @Email(message = "Invalid email format.")
        @Size(max = 254, message = "The email cannot exceed 254 characters.")
        String email,

        @NotBlank(message = "Password is required.")
        @Size(min = 10, max = 128, message = "The password must be between 10 and 128 characters.")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$",
                message = "The password must contain at least one letter and one digit.")
        String password,

        @NotBlank(message = "Display name is required.")
        @Size(min = 2, max = 80, message = "The display name must be between 2 and 80 characters.")
        String displayName
) {
}
