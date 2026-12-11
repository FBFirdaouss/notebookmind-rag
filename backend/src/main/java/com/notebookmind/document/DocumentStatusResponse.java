package com.notebookmind.document;

import java.time.Instant;

/**
 * Etat de traitement d'un document, concu pour le polling cote client.
 */
public record DocumentStatusResponse(
        String documentId,
        DocumentStatus status,
        boolean processing,
        int pageCount,
        int chunkCount,
        String errorCode,
        String errorMessage,
        Instant updatedAt
) {

    public static DocumentStatusResponse from(Document document) {
        return new DocumentStatusResponse(
                document.getId(),
                document.getStatus(),
                document.getStatus().isProcessing(),
                document.getPageCount(),
                document.getChunkCount(),
                document.getErrorCode(),
                document.getErrorMessage(),
                document.getUpdatedAt());
    }
}
