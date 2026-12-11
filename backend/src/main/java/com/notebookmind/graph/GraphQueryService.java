package com.notebookmind.graph;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.error.NotFoundException;
import com.notebookmind.common.util.TextNormalizer;
import com.notebookmind.graph.dto.GraphEdgeResponse;
import com.notebookmind.graph.dto.GraphNeighborhoodResponse;
import com.notebookmind.graph.dto.GraphNodeResponse;
import com.notebookmind.graph.dto.GraphResponse;
import com.notebookmind.graph.dto.GraphSearchResponse;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookService;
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
 * Lecture et exploration du graphe d'un notebook.
 *
 * <p>Toutes les methodes verifient d'abord la propriete du notebook (404 sinon). Les vues sont
 * bornees par {@code app.graph.max-nodes} et {@code max-edges} ; le drapeau {@code truncated}
 * previent le client que la vue n'est pas exhaustive. La recherche est lexicale et deterministe,
 * sans appel au modele.</p>
 */
@Service
public class GraphQueryService {

    private static final int SEARCH_LIMIT = 20;
    private static final int MIN_TOKEN_LENGTH = 3;
    private static final Set<String> STOPWORDS = Set.of(
            "les", "des", "une", "est", "que", "qui", "quoi", "dans", "pour", "avec",
            "sur", "par", "aux", "ses", "son", "sa", "ce", "cet", "cette", "ces",
            "quel", "quelle", "quels", "quelles", "comment", "pourquoi", "entre",
            "plus", "moins", "sont", "ont", "ete", "the", "and", "for");

    private final NotebookService notebookService;
    private final GraphNodeRepository nodeRepository;
    private final GraphEdgeRepository edgeRepository;
    private final GraphIndexingDispatcher dispatcher;
    private final AppProperties.Graph config;

    public GraphQueryService(NotebookService notebookService,
                             GraphNodeRepository nodeRepository,
                             GraphEdgeRepository edgeRepository,
                             GraphIndexingDispatcher dispatcher,
                             AppProperties properties) {
        this.notebookService = notebookService;
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.dispatcher = dispatcher;
        this.config = properties.graph();
    }

    public GraphResponse overview(String ownerId, String notebookId) {
        return graph(notebookService.requireOwned(ownerId, notebookId));
    }

    public GraphSearchResponse search(String ownerId, String notebookId, String query) {
        Notebook notebook = notebookService.requireOwned(ownerId, notebookId);
        String normalizedQuery = TextNormalizer.normalizeForMatching(query);
        if (normalizedQuery.isEmpty()) {
            throw new AppException(
                    ErrorCode.VALIDATION_FAILED,
                    "La recherche de graphe exige un terme non vide.");
        }
        List<String> tokens = tokens(normalizedQuery);
        List<GraphNode> matches = nodeRepository.findByNotebookIdOrderByNameAsc(notebook.getId())
                .stream()
                .map(node -> new ScoredNode(node, score(node, normalizedQuery, tokens)))
                .filter(scored -> scored.score() > 0)
                .sorted(Comparator.comparingInt(ScoredNode::score).reversed()
                        .thenComparing(scored -> scored.node().getName()))
                .limit(SEARCH_LIMIT)
                .map(ScoredNode::node)
                .toList();
        return new GraphSearchResponse(
                query.strip(),
                matches.size(),
                matches.stream().map(GraphNodeResponse::from).toList());
    }

    /**
     * Voisinage d'une entite, parcouru en largeur (aretes traitees comme non orientees).
     */
    public GraphNeighborhoodResponse neighborhood(String ownerId,
                                                  String notebookId,
                                                  String entityId,
                                                  int requestedDepth) {
        Notebook notebook = notebookService.requireOwned(ownerId, notebookId);
        GraphNode center = nodeRepository.findByIdAndNotebookId(entityId, notebookId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.GRAPH_ENTITY_NOT_FOUND, "Entite introuvable dans ce graphe."));

        int depth = Math.max(1, Math.min(requestedDepth, config.maxHopDepth()));
        Map<String, GraphNode> nodes = new LinkedHashMap<>();
        nodes.put(center.getId(), center);
        List<GraphEdge> edges = edgeRepository.findByNotebookId(notebookId);
        Map<String, List<GraphEdge>> adjacency = adjacency(edges);

        Deque<Frontier> queue = new ArrayDeque<>();
        queue.add(new Frontier(center.getId(), 0));
        Set<String> edgeIds = new LinkedHashSet<>();
        boolean truncated = false;
        while (!queue.isEmpty()) {
            Frontier frontier = queue.poll();
            if (frontier.depth() >= depth) {
                continue;
            }
            for (GraphEdge edge : adjacency.getOrDefault(frontier.nodeId(), List.of())) {
                String neighborId = edge.getSourceId().equals(frontier.nodeId())
                        ? edge.getTargetId()
                        : edge.getSourceId();
                if (!nodes.containsKey(neighborId)
                        && nodes.size() >= config.maxNodes()) {
                    truncated = true;
                    continue;
                }
                if (edgeIds.size() >= config.maxEdges()) {
                    truncated = true;
                    break;
                }
                GraphNode neighbor = nodeRepository.findById(neighborId).orElse(null);
                if (neighbor == null || !notebookId.equals(neighbor.getNotebookId())) {
                    continue;
                }
                edgeIds.add(edge.getId());
                if (nodes.putIfAbsent(neighborId, neighbor) == null) {
                    queue.add(new Frontier(neighborId, frontier.depth() + 1));
                }
            }
        }

        List<GraphEdgeResponse> keptEdges = edges.stream()
                .filter(edge -> edgeIds.contains(edge.getId()))
                .map(GraphEdgeResponse::from)
                .toList();
        return new GraphNeighborhoodResponse(
                notebookId,
                notebook.getGraphStatus(),
                center.getId(),
                depth,
                nodes.size(),
                keptEdges.size(),
                truncated,
                nodes.values().stream().map(GraphNodeResponse::from).toList(),
                keptEdges);
    }

    /**
     * Relance une reconstruction complete en arriere-plan.
     *
     * <p>Le statut passe immediatement a {@code INDEXING} pour que le client sache que la demande
     * a ete prise en compte ; le resultat se lit ensuite via {@code GET .../graph}.</p>
     */
    public GraphResponse reindex(String ownerId, String notebookId) {
        notebookService.requireOwned(ownerId, notebookId);
        if (!config.enabled()) {
            throw new AppException(
                    ErrorCode.VALIDATION_FAILED,
                    "Le graphe de connaissances est desactive par la configuration.");
        }
        dispatcher.submit(notebookId);
        return graph(notebookService.requireOwned(ownerId, notebookId));
    }

    private GraphResponse graph(Notebook notebook) {
        List<GraphNode> allNodes = nodeRepository.findByNotebookIdOrderByNameAsc(notebook.getId());
        List<GraphEdge> allEdges = edgeRepository.findByNotebookId(notebook.getId());

        List<GraphNode> keptNodes = allNodes.stream().limit(config.maxNodes()).toList();
        Set<String> keptIds = new HashSet<>();
        keptNodes.forEach(node -> keptIds.add(node.getId()));

        List<GraphEdge> keptEdges = new ArrayList<>();
        for (GraphEdge edge : allEdges) {
            if (keptEdges.size() >= config.maxEdges()) {
                break;
            }
            if (keptIds.contains(edge.getSourceId()) && keptIds.contains(edge.getTargetId())) {
                keptEdges.add(edge);
            }
        }

        boolean truncated = keptNodes.size() < allNodes.size()
                || keptEdges.size() < allEdges.size();
        return new GraphResponse(
                notebook.getId(),
                notebook.getGraphStatus(),
                config.enabled(),
                allNodes.size(),
                allEdges.size(),
                truncated,
                keptNodes.stream().map(GraphNodeResponse::from).toList(),
                keptEdges.stream().map(GraphEdgeResponse::from).toList());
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

    private static int score(GraphNode node, String normalizedQuery, List<String> queryTokens) {
        String name = node.getNormalizedName() == null
                ? TextNormalizer.normalizeForMatching(node.getName())
                : node.getNormalizedName();
        if (name.equals(normalizedQuery)) {
            return 100;
        }
        if (name.startsWith(normalizedQuery)) {
            return 80;
        }
        if (name.contains(normalizedQuery)) {
            return 60;
        }
        for (String alias : node.getAliases()) {
            String normalizedAlias = TextNormalizer.normalizeForMatching(alias);
            if (normalizedAlias.equals(normalizedQuery)) {
                return 70;
            }
            if (normalizedAlias.contains(normalizedQuery)) {
                return 50;
            }
        }
        int overlap = 0;
        for (String token : tokens(name)) {
            if (queryTokens.contains(token)) {
                overlap++;
            }
        }
        return overlap * 10;
    }

    private static List<String> tokens(String normalizedText) {
        List<String> tokens = new ArrayList<>();
        for (String token : normalizedText.split(" ")) {
            if (token.length() >= MIN_TOKEN_LENGTH && !STOPWORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private record ScoredNode(GraphNode node, int score) {
    }

    private record Frontier(String nodeId, int depth) {
    }
}
