package com.notebookmind.graph;

import java.util.List;

/**
 * Fait issu du graphe, rattache aux passages qui le prouvent.
 *
 * <p>{@code sourceIndexes} contient des numeros 1-based alignes sur la liste de passages
 * retournee par {@link GraphRetrievalService}. Un fait sans passage n'est jamais transmis au
 * modele : il ne serait pas citable.</p>
 */
public record GraphFact(
        String text,
        List<Integer> sourceIndexes
) {
}
