package com.notebookmind.document;

import java.time.Instant;

/**
 * Representation publique d'un document importe.
 */
public record DocumentResponse(
        String id,
        String notebookId,
        String filename,
        String mimeType,
        long sizeBytes,
        String sha256,
        int pageCount,
        int chunkCount,
        DocumentStatus status,
        String errorCode,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt
) {

    public static DocumentResponse from(Document document) {
        return new DocumentResponse(
                document.getId(),
                document.getNotebookId(),
                document.getOriginalFilename(),
                document.getMimeType(),
                document.getSizeBytes(),
                document.getSha256(),
                document.getPageCount(),
                document.getChunkCount(),
                document.getStatus(),
                document.getErrorCode(),
                document.getErrorMessage(),
                document.getCreatedAt(),
                document.getUpdatedAt());
    }
}
