package com.notebookmind.document.extract;

/**
 * Texte extrait d'une page.
 *
 * @param pageNumber numero de page reel (1-based) pour un PDF, {@code null} pour un DOCX
 * @param text       texte nettoye de la page, eventuellement vide
 */
public record ExtractedPage(Integer pageNumber, String text) {
}
