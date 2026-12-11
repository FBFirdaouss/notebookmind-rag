package com.notebookmind.graph.dto;

import com.notebookmind.notebook.GraphStatus;

import java.util.List;

/**
 * Vue d'ensemble ou sous-graphe d'un notebook.
 *
 * <p>{@code truncated} signale que le plafond de noeuds ou d'aretes a ete atteint : le client ne
 * doit pas supposer que la vue est exhaustive. {@code enabled} reflete la configuration du
 * module, pas l'etat du graphe.</p>
 */
public record GraphResponse(
        String notebookId,
        GraphStatus status,
        boolean enabled,
        int nodeCount,
        int edgeCount,
        boolean truncated,
        List<GraphNodeResponse> nodes,
        List<GraphEdgeResponse> edges
) {
}
