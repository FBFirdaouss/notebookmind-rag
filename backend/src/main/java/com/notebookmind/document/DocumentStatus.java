package com.notebookmind.document;

/**
 * Etats du cycle de vie d'un document.
 *
 * <p>L'etape 4 s'arrete a {@link #CHUNKED} : le texte est extrait et decoupe, mais les vecteurs
 * ne sont pas encore calcules. L'etape 5 poursuit avec {@link #EMBEDDING},
 * {@link #INDEXING_VECTORS} puis {@link #READY}.</p>
 */
public enum DocumentStatus {
    UPLOADED,
    VALIDATING,
    EXTRACTING,
    CHUNKING,
    CHUNKED,
    EMBEDDING,
    INDEXING_VECTORS,
    EXTRACTING_GRAPH,
    READY,
    FAILED,
    REINDEX_REQUIRED;

    /**
     * Vrai si un traitement est en cours : la suppression et une nouvelle reindexation sont
     * refusees pour eviter deux ecritures concurrentes sur les chunks.
     */
    public boolean isProcessing() {
        return switch (this) {
            case UPLOADED, VALIDATING, EXTRACTING, CHUNKING,
                 EMBEDDING, INDEXING_VECTORS, EXTRACTING_GRAPH -> true;
            case CHUNKED, READY, FAILED, REINDEX_REQUIRED -> false;
        };
    }
}
