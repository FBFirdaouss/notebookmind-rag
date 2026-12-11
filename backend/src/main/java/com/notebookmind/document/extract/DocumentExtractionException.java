package com.notebookmind.document.extract;

/**
 * Echec d'extraction (fichier illisible, protege par mot de passe, format incoherent).
 * Le document reste stocke et peut etre reindexe apres correction du fichier.
 */
public class DocumentExtractionException extends RuntimeException {

    public DocumentExtractionException(String message) {
        super(message);
    }

    public DocumentExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}
