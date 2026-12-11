package com.notebookmind.rag;

/**
 * Tour de conversation transmis au modele pour la memoire courte.
 *
 * @param role    {@code USER} ou {@code ASSISTANT}
 * @param content texte deja produit, jamais reecrit
 */
public record ChatTurn(String role, String content) {
}
