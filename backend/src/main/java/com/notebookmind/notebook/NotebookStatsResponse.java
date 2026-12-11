package com.notebookmind.notebook;

import java.time.Instant;

/**
 * Statistiques d'usage d'un notebook, utilisees par le tableau de bord Web et Mobile.
 */
public record NotebookStatsResponse(
        String notebookId,
        int documentCount,
        int documentLimit,
        int remainingDocuments,
        GraphStatus graphStatus,
        Instant createdAt,
        Instant updatedAt
) {

    public static NotebookStatsResponse from(Notebook notebook, int documentLimit) {
        int remaining = Math.max(0, documentLimit - notebook.getDocumentCount());
        return new NotebookStatsResponse(
                notebook.getId(),
                notebook.getDocumentCount(),
                documentLimit,
                remaining,
                notebook.getGraphStatus(),
                notebook.getCreatedAt(),
                notebook.getUpdatedAt());
    }
}
