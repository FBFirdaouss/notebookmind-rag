package com.notebookmind.chat;

/**
 * Mode de recuperation demande pour un message.
 *
 * <p>Le contrat expose les trois modes des le depart. Seul {@link #RAG} est implemente a l'etape
 * 6 ; les autres sont refuses explicitement tant que leur pipeline n'existe pas.</p>
 */
public enum ChatMode {
    RAG,
    GRAPH_RAG,
    HYBRID
}
