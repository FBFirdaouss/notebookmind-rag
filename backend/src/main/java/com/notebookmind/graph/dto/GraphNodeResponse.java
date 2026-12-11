package com.notebookmind.graph.dto;

import com.notebookmind.graph.GraphNode;

import java.util.List;

/**
 * Representation d'une entite pour l'exploration du graphe.
 */
public record GraphNodeResponse(
        String id,
        String name,
        String type,
        String description,
        List<String> aliases,
        int chunkCount,
        int documentCount
) {

    public static GraphNodeResponse from(GraphNode node) {
        return new GraphNodeResponse(
                node.getId(),
                node.getName(),
                node.getType() == null ? "OTHER" : node.getType().name(),
                node.getDescription(),
                node.getAliases(),
                node.getChunkIds().size(),
                node.getDocumentIds().size());
    }
}
