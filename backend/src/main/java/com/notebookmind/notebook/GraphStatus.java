package com.notebookmind.notebook;

/**
 * Etat de l'indexation du graphe de connaissances d'un notebook.
 *
 * <p>Un notebook neuf n'a pas de graphe. L'indexation est declenchee apres l'ingestion des
 * documents (etape dediee) et peut echouer sans bloquer le RAG vectoriel.</p>
 */
public enum GraphStatus {
    NOT_INDEXED,
    INDEXING,
    INDEXED,
    FAILED
}
