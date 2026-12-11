package com.notebookmind.security.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Demande d'inscription.
 */
public record RegisterRequest(
        @NotBlank(message = "L'email est obligatoire.")
        @Email(message = "Format d'email invalide.")
        @Size(max = 254, message = "L'email ne peut pas depasser 254 caracteres.")
        String email,

        @NotBlank(message = "Le mot de passe est obligatoire.")
        @Size(min = 10, max = 128, message = "Le mot de passe doit contenir entre 10 et 128 caracteres.")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$",
                message = "Le mot de passe doit contenir au moins une lettre et un chiffre.")
        String password,

        @NotBlank(message = "Le nom affiche est obligatoire.")
        @Size(min = 2, max = 80, message = "Le nom affiche doit contenir entre 2 et 80 caracteres.")
        String displayName
) {
}
