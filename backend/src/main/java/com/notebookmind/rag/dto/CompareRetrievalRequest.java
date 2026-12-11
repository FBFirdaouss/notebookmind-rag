package com.notebookmind.rag.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Demande de comparaison des trois modes de retrieval pour une question.
 */
public record CompareRetrievalRequest(
        @NotBlank @Size(max = 4000) String question
) {
}
