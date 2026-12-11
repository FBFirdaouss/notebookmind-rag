package com.notebookmind.rag.dto;

import java.util.List;

/**
 * Fait du graphe avec les marqueurs des passages qui le prouvent.
 */
public record ComparedFactResponse(
        String text,
        List<Integer> sourceIndexes
) {
}
