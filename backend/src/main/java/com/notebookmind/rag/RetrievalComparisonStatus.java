package com.notebookmind.rag;

/**
 * Etat d'une source de retrieval dans une comparaison de modes.
 *
 * <p>{@code EMPTY} signifie que la source a fonctionne mais n'a produit aucune preuve ;
 * {@code VECTOR_UNAVAILABLE} signale une panne Chroma ou Gemini ; {@code GRAPH_NOT_INDEXED}
 * indique que le graphe n'a pas encore ete construit. Ces etats sont des diagnostics, pas des
 * erreurs HTTP : l'endpoint de comparaison les expose mode par mode.</p>
 */
public enum RetrievalComparisonStatus {
    OK,
    EMPTY,
    VECTOR_UNAVAILABLE,
    GRAPH_DISABLED,
    GRAPH_NOT_INDEXED,
    ERROR
}
