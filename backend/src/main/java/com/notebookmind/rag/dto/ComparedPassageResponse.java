package com.notebookmind.rag.dto;

/**
 * Passage retenu par un mode, avec un extrait court pour l'affichage comparatif.
 *
 * <p>{@code score} depend du mode : similarite cosinus pour {@code RAG}, score RRF pour
 * {@code HYBRID}, score neutre pour {@code GRAPH_RAG}. Le score n'est donc comparable qu'a
 * l'interieur d'un meme mode.</p>
 */
public record ComparedPassageResponse(
        String chunkId,
        String documentId,
        String filename,
        Integer pageStart,
        Integer pageEnd,
        String excerpt,
        double score
) {
}
