package com.notebookmind.rag;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.embedding.EmbeddingException;
import com.notebookmind.graph.GraphEvidence;
import com.notebookmind.graph.GraphFact;
import com.notebookmind.graph.GraphRetrievalService;
import com.notebookmind.notebook.GraphStatus;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.vectorstore.VectorStoreException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Retrieval hybride : fusion RRF des passages vectoriels et des passages du graphe.
 *
 * <p>Les deux retrievals sont independants. Si le graphe n'est pas indexe, ou si le module est
 * desactive, le mode hybride reste utilisable en vectoriel seul : c'est un repli explicite,
 * signale par {@code graphUsed=false}. A l'inverse, une panne Chroma n'empeche pas de repondre
 * depuis le graphe lorsque celui-ci contient des preuves ; la panne n'est propagee que si aucune
 * source n'est disponible, pour ne jamais masquer une indisponibilite totale.</p>
 *
 * <p>Les faits du graphe sont conserves uniquement si leurs chunks figurent dans le contexte
 * final : un fait sans passage citable est supprime.</p>
 */
@Service
public class HybridRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(HybridRetrievalService.class);

    private final VectorRetrievalService vectorRetrievalService;
    private final GraphRetrievalService graphRetrievalService;
    private final AppProperties.Rag rag;
    private final AppProperties.Graph graphConfig;

    public HybridRetrievalService(VectorRetrievalService vectorRetrievalService,
                                  GraphRetrievalService graphRetrievalService,
                                  AppProperties properties) {
        this.vectorRetrievalService = vectorRetrievalService;
        this.graphRetrievalService = graphRetrievalService;
        this.rag = properties.rag();
        this.graphConfig = properties.graph();
    }

    public HybridEvidence retrieve(Notebook notebook, String question) {
        List<RetrievedPassage> vectorPassages = List.of();
        RuntimeException vectorFailure = null;
        try {
            vectorPassages = vectorRetrievalService.retrieve(notebook, question);
        } catch (EmbeddingException | VectorStoreException exception) {
            vectorFailure = exception;
            log.warn("Recherche vectorielle indisponible pour le notebook {} : {}",
                    notebook.getId(), exception.getMessage());
        }

        HybridEvidence evidence = combine(notebook, question, vectorPassages);
        if (evidence.isEmpty() && vectorFailure != null) {
            throw vectorFailure;
        }
        return evidence;
    }

    /**
     * Combine un classement vectoriel deja calcule avec le graphe.
     *
     * <p>Utilise par le chat, qui gere lui-meme l'echec vectoriel, et par l'API de comparaison,
     * qui reutilise un unique appel d'embedding pour les modes RAG et hybride.</p>
     */
    public HybridEvidence combine(Notebook notebook,
                                  String question,
                                  List<RetrievedPassage> vectorPassages) {
        List<RetrievedPassage> vector = vectorPassages == null ? List.of() : vectorPassages;
        boolean graphAvailable = graphConfig.enabled()
                && notebook.getGraphStatus() == GraphStatus.INDEXED;

        GraphEvidence graphEvidence = GraphEvidence.empty();
        if (graphAvailable) {
            graphEvidence = graphRetrievalService.retrieve(notebook, question);
        }

        if (vector.isEmpty() && graphEvidence.isEmpty()) {
            return HybridEvidence.empty(false, false);
        }

        List<RrfFusion.FusedPassage> fused = RrfFusion.fuse(
                vector,
                graphEvidence.passages(),
                rag.rrfK(),
                rag.graphWeight());

        Map<String, Integer> indexByChunk = new HashMap<>();
        List<RetrievedPassage> selected = selectWithinBudget(fused, indexByChunk);
        if (selected.isEmpty()) {
            return HybridEvidence.empty(!vector.isEmpty(), false);
        }

        List<GraphFact> facts = remapFacts(
                graphEvidence.facts(), graphEvidence.passages(), indexByChunk);
        boolean vectorUsed = !vector.isEmpty();
        // graphUsed ne vaut true que si une preuve graphe a reellement survecu au budget.
        Set<String> selectedChunkIds = indexByChunk.keySet();
        boolean graphUsed = graphAvailable && graphEvidence.passages().stream()
                .anyMatch(passage -> passage.chunkId() != null
                        && selectedChunkIds.contains(passage.chunkId()));
        log.debug("Hybride {} : {} passage(s) vectoriel(s), {} graphe, {} fusionne(s), {} fait(s).",
                notebook.getId(), vector.size(), graphEvidence.passages().size(),
                selected.size(), facts.size());
        return new HybridEvidence(List.copyOf(facts), List.copyOf(selected), vectorUsed, graphUsed);
    }

    private List<RetrievedPassage> selectWithinBudget(List<RrfFusion.FusedPassage> fused,
                                                      Map<String, Integer> indexByChunk) {
        int maxChunks = rag.maxContextChunks();
        int charBudget = rag.maxContextTokens() * 4;
        List<RetrievedPassage> selected = new ArrayList<>();
        int usedChars = 0;
        for (RrfFusion.FusedPassage candidate : fused) {
            if (selected.size() >= maxChunks) {
                break;
            }
            RetrievedPassage passage = candidate.passage();
            if (passage.text() == null || passage.text().isBlank()) {
                continue;
            }
            int length = passage.text().length();
            if (!selected.isEmpty() && usedChars + length > charBudget) {
                continue;
            }
            indexByChunk.put(passage.chunkId(), selected.size() + 1);
            selected.add(passage);
            usedChars += length;
        }
        return selected;
    }

    /**
     * Remappe les marqueurs {@code [S#]} des faits du graphe vers leur position dans le contexte
     * hybride. Un fait dont aucun chunk n'a ete retenu est abandonne.
     */
    private static List<GraphFact> remapFacts(List<GraphFact> facts,
                                              List<RetrievedPassage> graphPassages,
                                              Map<String, Integer> indexByChunk) {
        if (facts.isEmpty() || graphPassages.isEmpty()) {
            return List.of();
        }
        List<GraphFact> remapped = new ArrayList<>();
        for (GraphFact fact : facts) {
            Set<Integer> indexes = new LinkedHashSet<>();
            for (Integer graphIndex : fact.sourceIndexes()) {
                if (graphIndex == null || graphIndex < 1 || graphIndex > graphPassages.size()) {
                    continue;
                }
                String chunkId = graphPassages.get(graphIndex - 1).chunkId();
                Integer fusedIndex = indexByChunk.get(chunkId);
                if (fusedIndex != null) {
                    indexes.add(fusedIndex);
                }
            }
            if (!indexes.isEmpty()) {
                remapped.add(new GraphFact(fact.text(), List.copyOf(indexes)));
            }
        }
        return remapped;
    }
}
