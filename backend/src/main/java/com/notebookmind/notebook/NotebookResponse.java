package com.notebookmind.notebook;

import java.time.Instant;

/**
 * Representation publique d'un notebook.
 *
 * <p>Les champs techniques (collection Chroma, empreinte des embeddings) restent internes :
 * le client n'a besoin que du compteur de documents et de la limite applicable.</p>
 */
public record NotebookResponse(
        String id,
        String title,
        String description,
        int documentCount,
        int documentLimit,
        GraphStatus graphStatus,
        Instant createdAt,
        Instant updatedAt
) {

    public static NotebookResponse from(Notebook notebook, int documentLimit) {
        return new NotebookResponse(
                notebook.getId(),
                notebook.getTitle(),
                notebook.getDescription(),
                notebook.getDocumentCount(),
                documentLimit,
                notebook.getGraphStatus(),
                notebook.getCreatedAt(),
                notebook.getUpdatedAt());
    }
}
