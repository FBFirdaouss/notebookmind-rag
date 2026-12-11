package com.notebookmind.graph;

/**
 * Mention de relation rattachee a un chunk precis.
 */
public record GraphRelationObservation(
        String sourceName,
        String targetName,
        String type,
        String description,
        String chunkId,
        String documentId
) {
}
