package com.notebookmind.notebook.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Modification partielle d'un notebook. Un champ {@code null} est laisse inchange.
 */
public record UpdateNotebookRequest(
        @Size(min = 1, max = 120, message = "Le titre doit contenir entre 1 et 120 caracteres.")
        @Pattern(regexp = ".*\\S.*", message = "Le titre ne peut pas etre compose uniquement d'espaces.")
        String title,

        @Size(max = 2000, message = "La description ne peut pas depasser 2000 caracteres.")
        String description
) {
}
