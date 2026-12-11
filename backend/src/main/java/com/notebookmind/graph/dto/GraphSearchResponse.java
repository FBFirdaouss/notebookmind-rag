package com.notebookmind.graph.dto;

import java.util.List;

/**
 * Resultat d'une recherche lexicale dans les entites du notebook.
 */
public record GraphSearchResponse(
        String query,
        int totalElements,
        List<GraphNodeResponse> nodes
) {
}
