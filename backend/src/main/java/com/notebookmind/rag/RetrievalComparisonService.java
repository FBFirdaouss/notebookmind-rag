package com.notebookmind.rag;

import com.notebookmind.chat.ChatMode;
import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.util.TextNormalizer;
import com.notebookmind.embedding.EmbeddingException;
import com.notebookmind.graph.GraphEvidence;
import com.notebookmind.graph.GraphFact;
import com.notebookmind.graph.GraphRetrievalService;
import com.notebookmind.notebook.GraphStatus;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookService;
import com.notebookmind.rag.dto.ComparedFactResponse;
import com.notebookmind.rag.dto.ComparedPassageResponse;
import com.notebookmind.rag.dto.ModeComparisonResponse;
import com.notebookmind.rag.dto.RetrievalComparisonResponse;
import com.notebookmind.vectorstore.VectorStoreException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Compare les preuves produites par les trois modes de retrieval pour une meme question.
 *
 * <p>L'endpoint est un outil de diagnostic : il ne genere pas de reponse et ne fait donc qu'un
 * seul appel d'embedding, reutilise par les modes RAG et hybride. Les erreurs sont capturees
 * mode par mode afin de montrer, par exemple, un graphe non indexe ou Chroma indisponible sans
 * faire echouer toute la comparaison.</p>
 *
 * <p>La propriete du notebook est verifiee avant tout traitement : un notebook etranger renvoie
 * 404, jamais 403.</p>
 */
@Service
public class RetrievalComparisonService {

    private static final Logger log = LoggerFactory.getLogger(RetrievalComparisonService.class);
    private static final int MAX_EXCERPT_LENGTH = 300;

    private final NotebookService notebookService;
    private final VectorRetrievalService vectorRetrievalService;
    private final GraphRetrievalService graphRetrievalService;
    private final HybridRetrievalService hybridRetrievalService;
    private final AppProperties.Rag rag;
    private final AppProperties.Graph graphConfig;

    public RetrievalComparisonService(NotebookService notebookService,
                                      VectorRetrievalService vectorRetrievalService,
                                      GraphRetrievalService graphRetrievalService,
                                      HybridRetrievalService hybridRetrievalService,
                                      AppProperties properties) {
        this.notebookService = notebookService;
        this.vectorRetrievalService = vectorRetrievalService;
        this.graphRetrievalService = graphRetrievalService;
        this.hybridRetrievalService = hybridRetrievalService;
        this.rag = properties.rag();
        this.graphConfig = properties.graph();
    }

    public RetrievalComparisonResponse compare(String ownerId, String notebookId, String question) {
        Notebook notebook = notebookService.requireOwned(ownerId, notebookId);
        String normalizedQuestion = question.strip();

        long vectorStart = System.nanoTime();
        List<RetrievedPassage> vectorPassages = List.of();
        RuntimeException vectorFailure = null;
        try {
            vectorPassages = vectorRetrievalService.retrieve(notebook, normalizedQuestion);
        } catch (EmbeddingException | VectorStoreException exception) {
            vectorFailure = exception;
            log.warn("Comparaison : recherche vectorielle indisponible pour {} : {}",
                    notebook.getId(), exception.getMessage());
        } catch (RuntimeException exception) {
            vectorFailure = exception;
            log.error("Comparaison : echec vectoriel pour le notebook {}",
                    notebook.getId(), exception);
        }
        long vectorLatency = elapsed(vectorStart);

        List<ModeComparisonResponse> modes = new ArrayList<>(3);
        modes.add(ragFromVector(vectorPassages, vectorFailure, vectorLatency));
        modes.add(compareGraph(notebook, normalizedQuestion));
        modes.add(hybridFromVector(
                notebook, normalizedQuestion, vectorPassages, vectorFailure, vectorStart));

        return new RetrievalComparisonResponse(
                notebook.getId(),
                normalizedQuestion,
                rag.rrfK(),
                rag.graphWeight(),
                List.copyOf(modes));
    }

    private static ModeComparisonResponse ragFromVector(List<RetrievedPassage> passages,
                                                        RuntimeException vectorFailure,
                                                        long latencyMs) {
        if (vectorFailure != null) {
            boolean unavailable = isUnavailable(vectorFailure);
            return failure(
                    ChatMode.RAG,
                    unavailable
                            ? RetrievalComparisonStatus.VECTOR_UNAVAILABLE
                            : RetrievalComparisonStatus.ERROR,
                    latencyMs,
                    unavailable
                            ? "Recherche vectorielle indisponible (Chroma ou Gemini)."
                            : "La recherche vectorielle a echoue.");
        }
        return response(
                ChatMode.RAG,
                passages.isEmpty()
                        ? RetrievalComparisonStatus.EMPTY
                        : RetrievalComparisonStatus.OK,
                true, false, latencyMs, passages, List.of(), null);
    }

    private ModeComparisonResponse compareGraph(Notebook notebook, String question) {
        long start = System.nanoTime();
        if (!graphConfig.enabled()) {
            return failure(
                    ChatMode.GRAPH_RAG,
                    RetrievalComparisonStatus.GRAPH_DISABLED,
                    elapsed(start),
                    "Le graphe de connaissances est desactive par la configuration.");
        }
        if (notebook.getGraphStatus() != GraphStatus.INDEXED) {
            return failure(
                    ChatMode.GRAPH_RAG,
                    RetrievalComparisonStatus.GRAPH_NOT_INDEXED,
                    elapsed(start),
                    "Le graphe n'est pas encore indexe.");
        }
        try {
            GraphEvidence evidence = graphRetrievalService.retrieve(notebook, question);
            return response(
                    ChatMode.GRAPH_RAG,
                    evidence.isEmpty()
                            ? RetrievalComparisonStatus.EMPTY
                            : RetrievalComparisonStatus.OK,
                    false, true, elapsed(start), evidence.passages(), evidence.facts(), null);
        } catch (RuntimeException exception) {
            log.error("Comparaison GraphRAG impossible pour le notebook {}",
                    notebook.getId(), exception);
            return failure(
                    ChatMode.GRAPH_RAG,
                    RetrievalComparisonStatus.ERROR,
                    elapsed(start),
                    "La recherche dans le graphe a echoue.");
        }
    }

    private ModeComparisonResponse hybridFromVector(Notebook notebook,
                                                    String question,
                                                    List<RetrievedPassage> vectorPassages,
                                                    RuntimeException vectorFailure,
                                                    long vectorStart) {
        try {
            HybridEvidence evidence =
                    hybridRetrievalService.combine(notebook, question, vectorPassages);
            long latency = elapsed(vectorStart);
            if (evidence.isEmpty() && vectorFailure != null) {
                boolean unavailable = isUnavailable(vectorFailure);
                if (unavailable) {
                    log.warn("Comparaison hybride : aucune source disponible pour {} : {}",
                            notebook.getId(), vectorFailure.getMessage());
                } else {
                    log.error("Comparaison hybride : echec inattendu pour {}",
                            notebook.getId(), vectorFailure);
                }
                return failure(
                        ChatMode.HYBRID,
                        unavailable
                                ? RetrievalComparisonStatus.VECTOR_UNAVAILABLE
                                : RetrievalComparisonStatus.ERROR,
                        latency,
                        unavailable
                                ? "Recherche vectorielle indisponible et aucune preuve "
                                        + "dans le graphe."
                                : "La recherche hybride a echoue.");
            }
            return response(
                    ChatMode.HYBRID,
                    evidence.isEmpty()
                            ? RetrievalComparisonStatus.EMPTY
                            : RetrievalComparisonStatus.OK,
                    evidence.vectorUsed(), evidence.graphUsed(), latency,
                    evidence.passages(), evidence.facts(), null);
        } catch (RuntimeException exception) {
            log.error("Comparaison hybride impossible pour le notebook {}", notebook.getId(),
                    exception);
            return failure(
                    ChatMode.HYBRID,
                    RetrievalComparisonStatus.ERROR,
                    elapsed(vectorStart),
                    "La recherche hybride a echoue.");
        }
    }

    private static ModeComparisonResponse response(ChatMode mode,
                                                    RetrievalComparisonStatus status,
                                                    boolean vectorUsed,
                                                    boolean graphUsed,
                                                    long latencyMs,
                                                    List<RetrievedPassage> passages,
                                                    List<GraphFact> facts,
                                                    String message) {
        List<ComparedPassageResponse> chunks = passages.stream()
                .map(RetrievalComparisonService::passage)
                .toList();
        List<ComparedFactResponse> comparedFacts = facts.stream()
                .map(fact -> new ComparedFactResponse(fact.text(), fact.sourceIndexes()))
                .toList();
        return new ModeComparisonResponse(
                mode,
                status,
                vectorUsed,
                graphUsed,
                latencyMs,
                chunks.size(),
                comparedFacts.size(),
                chunks,
                comparedFacts,
                message);
    }

    private static ModeComparisonResponse failure(ChatMode mode,
                                                  RetrievalComparisonStatus status,
                                                  long latencyMs,
                                                  String message) {
        return new ModeComparisonResponse(
                mode, status, false, false, latencyMs, 0, 0,
                List.of(), List.of(), message);
    }

    private static ComparedPassageResponse passage(RetrievedPassage passage) {
        return new ComparedPassageResponse(
                passage.chunkId(),
                passage.documentId(),
                passage.filename(),
                passage.pageStart(),
                passage.pageEnd(),
                truncate(TextNormalizer.toSingleLine(passage.text())),
                passage.score());
    }

    private static String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() <= MAX_EXCERPT_LENGTH
                ? text
                : text.substring(0, MAX_EXCERPT_LENGTH);
    }

    /**
     * Distingue une indisponibilite attendue (Chroma/Gemini) d'un echec inattendu.
     */
    private static boolean isUnavailable(RuntimeException failure) {
        return failure instanceof EmbeddingException
                || failure instanceof VectorStoreException;
    }

    private static long elapsed(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
