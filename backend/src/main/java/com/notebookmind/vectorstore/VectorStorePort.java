package com.notebookmind.vectorstore;

import java.util.List;

/**
 * Port de l'index vectoriel.
 *
 * <p>L'application ne depend jamais directement de Chroma : ce contrat permet de remplacer
 * l'adaptateur (ou d'utiliser un index en memoire dans les tests) sans toucher au pipeline
 * d'ingestion. Une collection correspond a un notebook.</p>
 */
public interface VectorStorePort {

    /**
     * Insere ou remplace les chunks fournis. Les identifiants sont stables : rejouer un upsert
     * ne cree pas de doublon.
     */
    void upsert(String collectionName, List<VectorChunk> chunks);

    /**
     * Supprime tous les vecteurs d'un document (reindexation ou suppression).
     */
    void deleteDocument(String collectionName, String documentId);

    /**
     * Vide la collection d'un notebook (suppression du notebook).
     */
    void deleteCollection(String collectionName);
}
