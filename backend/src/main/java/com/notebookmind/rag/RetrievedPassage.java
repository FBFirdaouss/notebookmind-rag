package com.notebookmind.rag;

/**
 * Passage documentaire retenu pour construire le contexte d'une reponse.
 *
 * <p>Le texte et la page proviennent du chunk indexe : ils ne sont jamais generes par le modele.
 * {@code pageStart} est nul pour un DOCX, dont la pagination n'est pas fiable.</p>
 */
public record RetrievedPassage(
        String chunkId,
        String documentId,
        String filename,
        Integer pageStart,
        Integer pageEnd,
        String text,
        double score
) {
}
