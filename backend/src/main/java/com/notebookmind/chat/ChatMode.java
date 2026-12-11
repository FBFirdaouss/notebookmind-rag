package com.notebookmind.chat;

/**
 * Mode de recuperation demande pour un message.
 *
 * <p>Les trois modes sont implementes : {@link #RAG} (vectoriel), {@link #GRAPH_RAG}
 * (graphe seul, sans repli vectoriel) et {@link #HYBRID} (fusion RRF des deux sources).</p>
 */
public enum ChatMode {
    RAG,
    GRAPH_RAG,
    HYBRID
}
