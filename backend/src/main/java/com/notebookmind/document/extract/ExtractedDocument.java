package com.notebookmind.document.extract;

import java.util.List;

/**
 * Resultat complet de l'extraction d'un document.
 *
 * @param mimeType type reel detecte
 * @param pageCount nombre de pages PDF, ou 0 si le format n'a pas de pagination stable
 * @param pages    pages dans l'ordre du document
 */
public record ExtractedDocument(String mimeType, int pageCount, List<ExtractedPage> pages) {

    public boolean hasText() {
        return pages.stream().anyMatch(page -> page.text() != null && !page.text().isBlank());
    }
}
