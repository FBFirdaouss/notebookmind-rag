package com.notebookmind.graph;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.document.Document;
import com.notebookmind.document.DocumentChunk;
import com.notebookmind.document.DocumentChunkRepository;
import com.notebookmind.document.DocumentRepository;
import com.notebookmind.document.DocumentStatus;
import com.notebookmind.notebook.GraphStatus;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookRepository;
import dev.langchain4j.model.chat.ChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reconstruction complete du graphe d'un notebook depuis les chunks des documents prets.
 *
 * <p>L'indexation est volontairement un reconstruit complet : supprimer un document ou en ajouter
 * un ne laisse jamais d'entites orphelines. Un verrou local par notebook serialise les demandes
 * concurrentes (auto-index et reindexation manuelle) ; une instance unique est supposee, ce qui
 * correspond au deploiement local du projet.</p>
 *
 * <p>En cas d'echec, le graphe precedent reste intact et le statut passe a {@code FAILED}. Le RAG
 * vectoriel n'est jamais bloque par un probleme de graphe.</p>
 */
@Service
public class GraphIndexingService {

    private static final Logger log = LoggerFactory.getLogger(GraphIndexingService.class);

    private final NotebookRepository notebookRepository;
    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final GraphNodeRepository nodeRepository;
    private final GraphEdgeRepository edgeRepository;
    private final GraphExtractionService extractionService;
    private final ObjectProvider<ChatModel> chatModels;
    private final MongoTemplate mongoTemplate;
    private final AppProperties.Graph config;
    private final Clock clock;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    public GraphIndexingService(NotebookRepository notebookRepository,
                                DocumentRepository documentRepository,
                                DocumentChunkRepository chunkRepository,
                                GraphNodeRepository nodeRepository,
                                GraphEdgeRepository edgeRepository,
                                GraphExtractionService extractionService,
                                ObjectProvider<ChatModel> chatModels,
                                MongoTemplate mongoTemplate,
                                AppProperties properties,
                                Clock clock) {
        this.notebookRepository = notebookRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
        this.extractionService = extractionService;
        this.chatModels = chatModels;
        this.mongoTemplate = mongoTemplate;
        this.config = properties.graph();
        this.clock = clock;
    }

    public void indexNotebook(String notebookId) {
        if (!config.enabled()) {
            log.debug("Graphe desactive : indexation ignoree pour {}.", notebookId);
            return;
        }
        synchronized (locks.computeIfAbsent(notebookId, ignored -> new Object())) {
            doIndex(notebookId);
        }
    }

    private void doIndex(String notebookId) {
        Notebook notebook = notebookRepository.findById(notebookId).orElse(null);
        if (notebook == null) {
            log.warn("Notebook {} introuvable : indexation du graphe ignoree.", notebookId);
            return;
        }
        markStatus(notebookId, GraphStatus.INDEXING);
        try {
            List<Document> documents = documentRepository
                    .findByNotebookIdAndOwnerIdOrderByCreatedAtAsc(notebookId, notebook.getOwnerId());
            List<Document> readyDocuments = documents.stream()
                    .filter(document -> document.getStatus() == DocumentStatus.READY)
                    .toList();
            if (readyDocuments.isEmpty()) {
                clearGraph(notebookId);
                markStatus(notebookId, GraphStatus.NOT_INDEXED);
                return;
            }

            Set<String> readyIds = new HashSet<>();
            Map<String, String> filenames = new HashMap<>();
            for (Document document : readyDocuments) {
                readyIds.add(document.getId());
                filenames.put(document.getId(), document.getOriginalFilename());
            }
            List<DocumentChunk> chunks = chunkRepository
                    .findByNotebookIdOrderByDocumentIdAscChunkIndexAsc(notebookId)
                    .stream()
                    .filter(chunk -> readyIds.contains(chunk.getDocumentId()))
                    .toList();
            if (chunks.isEmpty()) {
                clearGraph(notebookId);
                markStatus(notebookId, GraphStatus.NOT_INDEXED);
                return;
            }

            ChatModel model = chatModels.getIfAvailable();
            if (model == null) {
                throw new GraphExtractionException(
                        "GEMINI_API_KEY n'est pas definie : impossible d'extraire le graphe.");
            }

            List<GraphEntityObservation> entities = new ArrayList<>();
            List<GraphRelationObservation> relations = new ArrayList<>();
            for (List<DocumentChunk> batch : batches(chunks)) {
                GraphExtractionService.GraphBatch extracted =
                        extractionService.extract(model, batch, filenames);
                entities.addAll(extracted.entities());
                relations.addAll(extracted.relations());
            }

            GraphResolver.Result resolved =
                    GraphResolver.resolve(notebookId, entities, relations);
            if (!notebookRepository.existsById(notebookId)) {
                log.warn("Notebook {} supprime pendant l'indexation : graphe non ecrit.", notebookId);
                return;
            }
            if (resolved.nodes().isEmpty()) {
                // Extraction reussie mais sans entite exploitable : aucun graphe a exposer.
                clearGraph(notebookId);
                markStatus(notebookId, GraphStatus.NOT_INDEXED);
                log.info("Graphe du notebook {} vide : statut NOT_INDEXED.", notebookId);
                return;
            }

            edgeRepository.deleteByNotebookId(notebookId);
            nodeRepository.deleteByNotebookId(notebookId);
            nodeRepository.saveAll(resolved.nodes());
            edgeRepository.saveAll(resolved.edges());
            if (!notebookRepository.existsById(notebookId)) {
                // Le notebook a ete supprime pendant l'ecriture : aucune donnee orpheline.
                clearGraph(notebookId);
                log.warn("Notebook {} supprime pendant l'ecriture du graphe.", notebookId);
                return;
            }
            markStatus(notebookId, GraphStatus.INDEXED);
            log.info("Graphe du notebook {} pret : {} entite(s), {} relation(s), {} chunk(s).",
                    notebookId, resolved.nodes().size(), resolved.edges().size(), chunks.size());
        } catch (GraphExtractionException exception) {
            log.warn("Extraction du graphe impossible pour le notebook {} : {}",
                    notebookId, exception.getMessage());
            markStatus(notebookId, GraphStatus.FAILED);
        } catch (Exception exception) {
            log.error("Indexation du graphe impossible pour le notebook {}", notebookId, exception);
            markStatus(notebookId, GraphStatus.FAILED);
        }
    }

    private List<List<DocumentChunk>> batches(List<DocumentChunk> chunks) {
        List<List<DocumentChunk>> batches = new ArrayList<>();
        List<DocumentChunk> current = new ArrayList<>();
        int chars = 0;
        for (DocumentChunk chunk : chunks) {
            int length = chunk.getText() == null ? 0 : chunk.getText().length();
            boolean full = current.size() >= config.chunkBatchSize()
                    || (!current.isEmpty() && chars + length > config.maxCharsPerCall());
            if (full) {
                batches.add(List.copyOf(current));
                current.clear();
                chars = 0;
            }
            current.add(chunk);
            chars += length;
        }
        if (!current.isEmpty()) {
            batches.add(List.copyOf(current));
        }
        return batches;
    }

    private void clearGraph(String notebookId) {
        edgeRepository.deleteByNotebookId(notebookId);
        nodeRepository.deleteByNotebookId(notebookId);
    }

    private void markStatus(String notebookId, GraphStatus status) {
        Instant now = clock.instant();
        mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(notebookId)),
                new Update().set("graphStatus", status).set("updatedAt", now),
                Notebook.class);
    }
}
