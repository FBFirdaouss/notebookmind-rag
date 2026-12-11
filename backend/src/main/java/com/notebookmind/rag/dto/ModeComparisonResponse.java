package com.notebookmind.rag.dto;

import com.notebookmind.chat.ChatMode;
import com.notebookmind.rag.RetrievalComparisonStatus;

import java.util.List;

/**
 * Resultat d'un mode dans la comparaison : sources, preuves, latence et etat.
 *
 * <p>{@code vectorUsed} et {@code graphUsed} rendent visible le repli eventuel du mode hybride ;
 * {@code message} n'est renseigne que pour les etats non nominaux.</p>
 */
public record ModeComparisonResponse(
        ChatMode mode,
        RetrievalComparisonStatus status,
        boolean vectorUsed,
        boolean graphUsed,
        long latencyMs,
        int chunkCount,
        int factCount,
        List<ComparedPassageResponse> chunks,
        List<ComparedFactResponse> facts,
        String message
) {
}
