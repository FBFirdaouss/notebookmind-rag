package com.notebookmind.graph.dto;

import com.notebookmind.notebook.GraphStatus;

import java.util.List;

/**
 * Voisinage d'une entite, parcouru en largeur jusqu'a une profondeur donnee.
 */
public record GraphNeighborhoodResponse(
        String notebookId,
        GraphStatus status,
        String entityId,
        int depth,
        int nodeCount,
        int edgeCount,
        boolean truncated,
        List<GraphNodeResponse> nodes,
        List<GraphEdgeResponse> edges
) {
}
