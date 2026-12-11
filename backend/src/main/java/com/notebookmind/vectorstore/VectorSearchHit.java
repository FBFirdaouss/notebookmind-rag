package com.notebookmind.vectorstore;

import java.util.Map;

/**
 * Resultat de recherche vectorielle.
 *
 * <p>Le score est la pertinence exposee par l'index (proche de 1 = tres proche). Le texte et les
 * metadonnees proviennent du chunk stocke, jamais d'une reconstruction generative.</p>
 */
public record VectorSearchHit(
        String id,
        double score,
        String text,
        Map<String, Object> metadata
) {
}
