package com.notebookmind.embedding;

/**
 * Echec de calcul d'embeddings (cle absente, quota Gemini, reponse invalide).
 */
public class EmbeddingException extends RuntimeException {

    public EmbeddingException(String message) {
        super(message);
    }

    public EmbeddingException(String message, Throwable cause) {
        super(message, cause);
    }
}
