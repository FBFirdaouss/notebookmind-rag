package com.notebookmind.graph;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.util.TextNormalizer;
import com.notebookmind.document.Document;
import com.notebookmind.document.DocumentChunk;
import com.notebookmind.document.DocumentChunkRepository;
import com.notebookmind.document.DocumentRepository;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.rag.RetrievedPassage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Retrieval GraphRAG : selection d'entites pertinentes, expansion du voisinage et preuves.
 *
 * <p>La question sert uniquement a choisir des entites de depart (correspondance lexicale
 * deterministe). Le voisinage est ensuite parcouru en largeur jusqu'a
 * {@code app.graph.max-hop-depth}. Chaque fait transmet au modele est rattache a des passages
 * reels : le modele ne peut citer que des chunks existants. Si aucune entite ne correspond, le
 * resultat est vide et l'appelant refuse de repondre : aucun repli vectoriel n'est effectue.</p>
 */
@Service
public class GraphRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(GraphRetrievalService.class);

    private static final int MAX_SEEDS = 5;
    private static final int MIN_TOKEN_LENGTH = 3;
    private static final int MAX_EXCERPT_LENGTH = 2_000;
    private static final int MAX_FACT_LENGTH = 500;
    private static final int MAX_FACTS = 40;
    private static final Set<String> STOPWORDS = Set.of(
            "les", "des", "une", "est", "que", "qui", "quoi", "dans", "pour", "avec",
            "sur", "par", "aux", "ses", "son", "sa", "ce", "cet", "cette", "ces",
            "quel", "quelle", "quels", "quelles", "comment", "pourquoi", "entre",
            "plus", "moins", "sont", "ont", "ete", "the", "and", "for");

    private final GraphNodeRepository nodeRepository;
    private final GraphEdgeRepository edgeRepository;
    private final DocumentChunkRepository chunkRepository;
    private final DocumentRepository documentRepository;
    private final AppProperties.Graph graphConfig;
    private final AppProperties.Rag ragConfig;

    public GraphRetrievalService(GraphNodeRepository nodeRepository,
                                 GraphEdgeRepository edgeRepository,
                                 DocumentChunkRepository chunkRepository,
                                 DocumentRepository documentRepository,
                                 AppProperties properties) {
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.chunkRepository = chunkRepository;
        this.documentRepository = documentRepository;
        this.graphConfig = properties.graph();
        this.ragConfig = properties.rag();
    }

    public GraphEvidence retrieve(Notebook notebook, String question) {
        List<String> questionTokens = tokens(TextNormalizer.normalizeForMatching(question));
        if (questionTokens.isEmpty()) {
            return GraphEvidence.empty();
        }
        List<GraphNode> allNodes = nodeRepository.findByNotebookId(notebook.getId());
        if (allNodes.isEmpty()) {
            return GraphEvidence.empty();
        }

        Map<String, GraphNode> nodesById = new HashMap<>();
        allNodes.forEach(node -> nodesById.put(node.getId(), node));

        List<GraphNode> seeds = allNodes.stream()
                .map(node -> new ScoredSeed(node, seedScore(node, question, questionTokens)))
                .filter(seed -> seed.score() > 0)
                .sorted(Comparator.comparingInt(ScoredSeed::score).reversed()
                        .thenComparing(seed -> seed.node().getName()))
                .limit(MAX_SEEDS)
                .map(ScoredSeed::node)
                .toList();
        if (seeds.isEmpty()) {
            return GraphEvidence.empty();
        }

        Map<String, List<GraphEdge>> adjacency = adjacency(
                edgeRepository.findByNotebookId(notebook.getId()));
        Map<String, GraphNode> visited = new LinkedHashMap<>();
        Set<String> visitedEdgeIds = new LinkedHashSet<>();
        Deque<Frontier> queue = new ArrayDeque<>();
        for (GraphNode seed : seeds) {
            visited.putIfAbsent(seed.getId(), seed);
            queue.add(new Frontier(seed.getId(), 0));
        }

        while (!queue.isEmpty()) {
            Frontier frontier = queue.poll();
            if (frontier.depth() >= graphConfig.maxHopDepth()) {
                continue;
            }
            for (GraphEdge edge : adjacency.getOrDefault(frontier.nodeId(), List.of())) {
                String neighborId = edge.getSourceId().equals(frontier.nodeId())
                        ? edge.getTargetId()
                        : edge.getSourceId();
                GraphNode neighbor = nodesById.get(neighborId);
                if (neighbor == null) {
                    continue;
                }
                if (!visited.containsKey(neighborId) && visited.size() >= graphConfig.maxNodes()) {
                    continue;
                }
                if (!visitedEdgeIds.contains(edge.getId())
                        && visitedEdgeIds.size() >= graphConfig.maxEdges()) {
                    continue;
                }
                visitedEdgeIds.add(edge.getId());
                if (visited.putIfAbsent(neighborId, neighbor) == null) {
                    queue.add(new Frontier(neighborId, frontier.depth() + 1));
                }
            }
        }

        List<GraphEdge> selectedEdges = adjacency.values().stream()
                .flatMap(List::stream)
                .filter(edge -> visitedEdgeIds.contains(edge.getId()))
                .distinct()
                .sorted(Comparator.comparingInt(GraphEdge::getWeight).reversed())
                .toList();

        List<RawFact> rawFacts = new ArrayList<>();
        for (GraphNode seed : seeds) {
            if (seed.getDescription() != null && !seed.getDescription().isBlank()) {
                rawFacts.add(new RawFact(
                        nodeLabel(seed), seed.getChunkIds()));
            }
        }
        for (GraphEdge edge : selectedEdges) {
            GraphNode source = nodesById.get(edge.getSourceId());
            GraphNode target = nodesById.get(edge.getTargetId());
            if (source == null || target == null) {
                continue;
            }
            rawFacts.add(new RawFact(edgeLabel(source, target, edge), edge.getChunkIds()));
        }
        if (rawFacts.isEmpty()) {
            return GraphEvidence.empty();
        }

        LinkedHashSet<String> candidateChunkIds = new LinkedHashSet<>();
        rawFacts.forEach(fact -> candidateChunkIds.addAll(fact.chunkIds()));

        Map<String, DocumentChunk> chunksById = new HashMap<>();
        for (DocumentChunk chunk : chunkRepository.findAllById(candidateChunkIds)) {
            if (notebook.getId().equals(chunk.getNotebookId())) {
                chunksById.put(chunk.getId(), chunk);
            }
        }

        List<DocumentChunk> selectedChunks = selectChunks(candidateChunkIds, chunksById);
        if (selectedChunks.isEmpty()) {
            return GraphEvidence.empty();
        }
        Map<String, String> filenames = filenames(selectedChunks);

        List<RetrievedPassage> passages = new ArrayList<>(selectedChunks.size());
        Map<String, Integer> indexByChunk = new HashMap<>();
        for (DocumentChunk chunk : selectedChunks) {
            indexByChunk.put(chunk.getId(), passages.size() + 1);
            passages.add(new RetrievedPassage(
                    chunk.getId(),
                    chunk.getDocumentId(),
                    filenames.get(chunk.getDocumentId()),
                    chunk.getPageStart(),
                    chunk.getPageEnd(),
                    truncate(chunk.getText(), MAX_EXCERPT_LENGTH),
                    1.0));
        }

        List<GraphFact> facts = new ArrayList<>();
        for (RawFact fact : rawFacts) {
            if (facts.size() >= MAX_FACTS) {
                break;
            }
            List<Integer> sourceIndexes = new ArrayList<>();
            for (String chunkId : fact.chunkIds()) {
                Integer index = indexByChunk.get(chunkId);
                if (index != null && !sourceIndexes.contains(index)) {
                    sourceIndexes.add(index);
                }
            }
            if (sourceIndexes.isEmpty()) {
                continue;
            }
            sourceIndexes.sort(Integer::compareTo);
            facts.add(new GraphFact(truncate(fact.text(), MAX_FACT_LENGTH),
                    List.copyOf(sourceIndexes)));
        }
        if (facts.isEmpty()) {
            return GraphEvidence.empty();
        }

        log.debug("Question {} : {} fait(s), {} passage(s), {} entite(s) visitee(s).",
                notebook.getId(), facts.size(), passages.size(), visited.size());
        return new GraphEvidence(List.copyOf(facts), List.copyOf(passages));
    }

    private List<DocumentChunk> selectChunks(Set<String> candidateChunkIds,
                                             Map<String, DocumentChunk> chunksById) {
        int maxChunks = ragConfig.maxContextChunks();
        int charBudget = ragConfig.maxContextTokens() * 4;
        List<DocumentChunk> selected = new ArrayList<>();
        int usedChars = 0;
        for (String chunkId : candidateChunkIds) {
            if (selected.size() >= maxChunks) {
                break;
            }
            DocumentChunk chunk = chunksById.get(chunkId);
            if (chunk == null || chunk.getText() == null || chunk.getText().isBlank()) {
                continue;
            }
            String text = chunk.getText().strip();
            if (!selected.isEmpty() && usedChars + text.length() > charBudget) {
                continue;
            }
            selected.add(chunk);
            usedChars += text.length();
        }
        return selected;
    }

    private Map<String, String> filenames(List<DocumentChunk> chunks) {
        Set<String> documentIds = new HashSet<>();
        chunks.forEach(chunk -> documentIds.add(chunk.getDocumentId()));
        Map<String, String> filenames = new HashMap<>();
        for (Document document : documentRepository.findAllById(documentIds)) {
            filenames.put(document.getId(), document.getOriginalFilename());
        }
        return filenames;
    }

    private static int seedScore(GraphNode node, String question, List<String> questionTokens) {
        String normalizedName = node.getNormalizedName() == null
                ? TextNormalizer.normalizeForMatching(node.getName())
                : node.getNormalizedName();
        String normalizedQuestion = TextNormalizer.normalizeForMatching(question);
        int score = 0;
        if (!normalizedName.isEmpty() && normalizedQuestion.contains(normalizedName)) {
            score += 30;
        }
        for (String token : tokens(normalizedName)) {
            if (questionTokens.contains(token)) {
                score += 10;
            }
        }
        for (String alias : node.getAliases()) {
            String normalizedAlias = TextNormalizer.normalizeForMatching(alias);
            if (!normalizedAlias.isEmpty() && normalizedQuestion.contains(normalizedAlias)) {
                score += 15;
            }
        }
        for (String token : tokens(TextNormalizer.normalizeForMatching(node.getDescription()))) {
            if (questionTokens.contains(token)) {
                score += 2;
            }
        }
        return score;
    }

    private static Map<String, List<GraphEdge>> adjacency(List<GraphEdge> edges) {
        Map<String, List<GraphEdge>> adjacency = new HashMap<>();
        for (GraphEdge edge : edges) {
            adjacency.computeIfAbsent(edge.getSourceId(), ignored -> new ArrayList<>()).add(edge);
            adjacency.computeIfAbsent(edge.getTargetId(), ignored -> new ArrayList<>()).add(edge);
        }
        for (List<GraphEdge> list : adjacency.values()) {
            list.sort(Comparator.comparingInt(GraphEdge::getWeight).reversed());
        }
        return adjacency;
    }

    private static List<String> tokens(String normalizedText) {
        List<String> tokens = new ArrayList<>();
        if (normalizedText == null || normalizedText.isBlank()) {
            return tokens;
        }
        for (String token : normalizedText.split(" ")) {
            if (token.length() >= MIN_TOKEN_LENGTH && !STOPWORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static String nodeLabel(GraphNode node) {
        String type = node.getType() == null ? "OTHER" : node.getType().name();
        return node.getName() + " (" + type + ") : " + node.getDescription();
    }

    private static String edgeLabel(GraphNode source, GraphNode target, GraphEdge edge) {
        StringBuilder label = new StringBuilder();
        label.append(source.getName())
                .append(" --")
                .append(edge.getType().replace('_', ' '))
                .append("--> ")
                .append(target.getName());
        if (edge.getDescription() != null && !edge.getDescription().isBlank()) {
            label.append(" : ").append(edge.getDescription());
        }
        return label.toString();
    }

    private static String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        String normalized = TextNormalizer.toSingleLine(text);
        return normalized.length() <= maxLength
                ? normalized
                : normalized.substring(0, maxLength);
    }

    private record ScoredSeed(GraphNode node, int score) {
    }

    private record Frontier(String nodeId, int depth) {
    }

    private record RawFact(String text, Set<String> chunkIds) {
    }
}
