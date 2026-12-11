package com.notebookmind.chat;

/**
 * Source affichee avec une reponse.
 *
 * <p>Les champs proviennent exclusivement du chunk indexe : document, page reelle (nulle pour un
 * DOCX), extrait et score. Le modele ne peut jamais fabriquer une source absente de cette liste.</p>
 */
public record Source(
        String marker,
        String chunkId,
        String documentId,
        String filename,
        Integer pageStart,
        Integer pageEnd,
        String excerpt,
        double score
) {
}
