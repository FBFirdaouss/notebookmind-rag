package com.notebookmind.graph;

import com.notebookmind.rag.RetrievedPassage;

import java.util.List;

/**
 * Contexte GraphRAG pour une question : faits relies et passages de preuve.
 *
 * <p>Une liste de faits vide signifie que le graphe ne couvre pas la question : l'appelant doit
 * refuser de repondre. Le mode GraphRAG ne bascule jamais sur la recherche vectorielle.</p>
 */
public record GraphEvidence(
        List<GraphFact> facts,
        List<RetrievedPassage> passages
) {

    public static GraphEvidence empty() {
        return new GraphEvidence(List.of(), List.of());
    }

    public boolean isEmpty() {
        return facts.isEmpty() || passages.isEmpty();
    }
}
