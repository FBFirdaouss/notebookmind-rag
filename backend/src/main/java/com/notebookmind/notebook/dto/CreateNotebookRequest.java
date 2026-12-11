package com.notebookmind.notebook.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Creation d'un notebook.
 */
public record CreateNotebookRequest(
        @NotBlank(message = "Le titre est obligatoire.")
        @Size(max = 120, message = "Le titre ne peut pas depasser 120 caracteres.")
        @Pattern(regexp = ".*\\S.*", message = "Le titre ne peut pas etre compose uniquement d'espaces.")
        String title,

        @Size(max = 2000, message = "La description ne peut pas depasser 2000 caracteres.")
        String description
) {
}
