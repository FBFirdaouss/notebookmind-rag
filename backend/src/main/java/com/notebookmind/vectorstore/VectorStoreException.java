package com.notebookmind.vectorstore;

/**
 * Echec de l'index vectoriel (Chroma injoignable, collection incompatible, reponse invalide).
 */
public class VectorStoreException extends RuntimeException {

    public VectorStoreException(String message) {
        super(message);
    }

    public VectorStoreException(String message, Throwable cause) {
        super(message, cause);
    }
}
