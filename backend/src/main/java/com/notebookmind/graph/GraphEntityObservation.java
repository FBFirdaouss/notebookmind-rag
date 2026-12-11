package com.notebookmind.graph;

import java.util.List;

/**
 * Mention d'entite rattachee a un chunk precis.
 */
public record GraphEntityObservation(
        String name,
        GraphEntityType type,
        String description,
        List<String> aliases,
        String chunkId,
        String documentId
) {
}
