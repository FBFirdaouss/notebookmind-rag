package com.notebookmind.chat;

/**
 * Mode de recuperation demande pour un message.
 *
 * <p>Le contrat expose les trois modes des le depart. {@link #RAG} et {@link #GRAPH_RAG} sont
 * implementes ; {@link #HYBRID} est refuse explicitement tant que la fusion RRF n'existe pas.</p>
 */
public enum ChatMode {
    RAG,
    GRAPH_RAG,
    HYBRID
}
