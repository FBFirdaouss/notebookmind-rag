package com.notebookmind.rag;

import com.notebookmind.graph.GraphFact;

import java.util.List;

/**
 * Resultat du retrieval hybride : passages fusionnes et faits du graphe remappes.
 *
 * <p>Contrairement au mode {@code GRAPH_RAG}, une liste de faits vide n'est pas un echec : elle
 * signifie que le graphe n'a pas apporte d'evidence et que les passages vectoriels suffisent.
 * L'appelant ne refuse que si aucun passage n'est disponible.</p>
 *
 * <p>{@code vectorUsed} et {@code graphUsed} indiquent quelles sources ont alimente la reponse ;
 * ils rendent le repli honnete visible dans l'API de comparaison.</p>
 */
public record HybridEvidence(
        List<GraphFact> facts,
        List<RetrievedPassage> passages,
        boolean vectorUsed,
        boolean graphUsed
) {

    public static HybridEvidence empty(boolean vectorUsed, boolean graphUsed) {
        return new HybridEvidence(List.of(), List.of(), vectorUsed, graphUsed);
    }

    public boolean isEmpty() {
        return passages.isEmpty();
    }
}
