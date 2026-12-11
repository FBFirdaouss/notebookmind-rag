package com.notebookmind.graph.dto;

import com.notebookmind.graph.GraphEdge;

/**
 * Representation d'une relation pour l'exploration du graphe.
 */
public record GraphEdgeResponse(
        String id,
        String sourceId,
        String targetId,
        String type,
        String description,
        int weight
) {

    public static GraphEdgeResponse from(GraphEdge edge) {
        return new GraphEdgeResponse(
                edge.getId(),
                edge.getSourceId(),
                edge.getTargetId(),
                edge.getType(),
                edge.getDescription(),
                edge.getWeight());
    }
}
