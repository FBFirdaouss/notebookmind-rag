package com.notebookmind.notebook.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Creation d'un notebook.
 */
public record CreateNotebookRequest(
        @NotBlank(message = "Title is required.")
        @Size(max = 120, message = "The title cannot exceed 120 characters.")
        @Pattern(regexp = ".*\\S.*", message = "The title cannot consist only of spaces.")
        String title,

        @Size(max = 2000, message = "The description cannot exceed 2000 characters.")
        String description
) {
}
