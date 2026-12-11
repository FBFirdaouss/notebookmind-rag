package com.notebookmind.rag.dto;

import java.util.List;

/**
 * Comparaison des retrievals RAG, GraphRAG et hybride pour une meme question.
 *
 * <p>La comparaison est volontairement limitee au retrieval : elle ne genere pas de reponse et
 * ne consomme donc que l'embedding de la question. La generation reste asynchrone et se compare
 * via les trois modes du chat, ou via RAGAS a l'etape 11.</p>
 */
public record RetrievalComparisonResponse(
        String notebookId,
        String question,
        int rrfK,
        double graphWeight,
        List<ModeComparisonResponse> modes
) {
}
