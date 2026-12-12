package com.notebookmind.notebook.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Modification partielle d'un notebook. Un champ {@code null} est laisse inchange.
 */
public record UpdateNotebookRequest(
        @Size(min = 1, max = 120, message = "The title must be between 1 and 120 characters.")
        @Pattern(regexp = ".*\\S.*", message = "The title cannot consist only of spaces.")
        String title,

        @Size(max = 2000, message = "The description cannot exceed 2000 characters.")
        String description
) {
}
