package com.notebookmind.graph;

/**
 * Echec d'extraction ou de parsing du graphe. Traduit en statut {@code FAILED} sur le notebook.
 */
public class GraphExtractionException extends RuntimeException {

    public GraphExtractionException(String message) {
        super(message);
    }

    public GraphExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}
