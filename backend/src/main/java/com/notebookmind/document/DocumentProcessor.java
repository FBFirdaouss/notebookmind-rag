package com.notebookmind.document;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.document.chunk.DocumentChunkDraft;
import com.notebookmind.document.chunk.DocumentChunker;
import com.notebookmind.document.extract.DocumentExtractionException;
import com.notebookmind.document.extract.DocumentExtractionService;
import com.notebookmind.document.extract.ExtractedDocument;
import com.notebookmind.document.upload.GridFsDocumentStorage;
import com.notebookmind.embedding.EmbeddingException;
import com.notebookmind.embedding.EmbeddingFingerprint;
import com.notebookmind.embedding.EmbeddingService;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookRepository;
import com.notebookmind.vectorstore.VectorChunk;
import com.notebookmind.vectorstore.VectorStoreException;
import com.notebookmind.vectorstore.VectorStorePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Pipeline d'ingestion : extraction, chunking, embeddings Gemini puis indexation Chroma.
 *
 * <p>Execute par l'executeur {@code ingestionExecutor} (voir {@link DocumentIngestionDispatcher}).
 * Chaque etape est persistee afin que l'API de statut reste honnete pendant le traitement.</p>
 *
 * <p>Un echec conserve le fichier GridFS et la place dans le quota : l'utilisateur peut relancer
 * la reindexation sans re-upload. Les vecteurs partiels sont supprimes pour ne jamais laisser
 * d'index incoherent.</p>
 */
@Service
public class DocumentProcessor {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessor.class);

    static final String EXTRACTION_FAILED = "DOCUMENT_EXTRACTION_FAILED";
    static final String PROCESSING_FAILED = "DOCUMENT_PROCESSING_FAILED";
    static final String VECTOR_INDEXING_FAILED = "VECTOR_INDEXING_FAILED";

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final NotebookRepository notebookRepository;
    private final GridFsDocumentStorage storage;
    private final DocumentExtractionService extractionService;
    private final DocumentChunker chunker;
    private final EmbeddingService embeddingService;
    private final VectorStorePort vectorStore;
    private final EmbeddingFingerprint fingerprint;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public DocumentProcessor(DocumentRepository documentRepository,
                             DocumentChunkRepository chunkRepository,
                             NotebookRepository notebookRepository,
                             GridFsDocumentStorage storage,
                             DocumentExtractionService extractionService,
                             DocumentChunker chunker,
                             EmbeddingService embeddingService,
                             VectorStorePort vectorStore,
                             ApplicationEventPublisher eventPublisher,
                             AppProperties properties,
                             Clock clock) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.notebookRepository = notebookRepository;
        this.storage = storage;
        this.extractionService = extractionService;
        this.chunker = chunker;
        this.embeddingService = embeddingService;
        this.vectorStore = vectorStore;
        this.eventPublisher = eventPublisher;
        this.fingerprint = EmbeddingFingerprint.from(properties.ai().embedding());
        this.clock = clock;
    }

    /**
     * Traite un document du debut a la fin. Ne propage jamais d'exception : tout echec est
     * traduit en statut {@code FAILED} avec un code exploitable.
     */
    public void process(String documentId) {
        Optional<Document> loaded = documentRepository.findById(documentId);
        if (loaded.isEmpty()) {
            log.warn("Document {} introuvable : ingestion ignoree.", documentId);
            return;
        }
        Document document = loaded.get();
        Notebook notebook = notebookRepository.findById(document.getNotebookId()).orElse(null);
        try {
            document.markExtracting(clock.instant());
            documentRepository.save(document);

            byte[] content = storage.load(document.getStoredFileId());
            ExtractedDocument extracted = extractionService.extract(content, document.getMimeType());

            document.markChunking();
            documentRepository.save(document);

            // Reindexation : on repart toujours d'un ensemble de chunks vide.
            chunkRepository.deleteByNotebookIdAndDocumentId(
                    document.getNotebookId(), document.getId());

            List<DocumentChunkDraft> drafts = chunker.chunk(extracted);
            if (drafts.isEmpty()) {
                fail(document, EXTRACTION_FAILED,
                        "Aucun texte exploitable dans le document. Un PDF scanne sans couche texte "
                                + "ne peut pas etre indexe sans OCR.");
                return;
            }

            List<DocumentChunk> chunks = drafts.stream()
                    .map(draft -> toChunk(document, draft))
                    .toList();
            chunks.forEach(chunk -> chunk.attachEmbeddingFingerprint(fingerprint.value()));
            List<DocumentChunk> savedChunks = chunkRepository.saveAll(chunks);
            document.markChunked(extracted.pageCount(), savedChunks.size(), clock.instant());
            documentRepository.save(document);

            if (notebook == null) {
                fail(document, PROCESSING_FAILED, "Notebook parent introuvable.");
                return;
            }
            if (!ensureCompatibleFingerprint(notebook)) {
                fail(document, ErrorCode.EMBEDDING_MODEL_MISMATCH.name(),
                        "Le modele d'embeddings du notebook differe de la configuration actuelle. "
                                + "Reindexez tous les documents du notebook.");
                return;
            }

            document.markEmbedding();
            documentRepository.save(document);

            // Idempotence : un rejeu remplace les vecteurs du document.
            vectorStore.deleteDocument(notebook.getChromaCollection(), document.getId());

            List<String> texts = savedChunks.stream().map(DocumentChunk::getText).toList();
            List<float[]> vectors = embeddingService.embedAll(texts);

            document.markIndexingVectors();
            documentRepository.save(document);

            vectorStore.upsert(
                    notebook.getChromaCollection(),
                    toVectorChunks(document, savedChunks, vectors));

            document.markReady(clock.instant());
            documentRepository.save(document);
            log.info("Document {} pret : {} page(s), {} chunk(s) indexes.",
                    document.getId(), extracted.pageCount(), savedChunks.size());
            publishReady(document);
        } catch (DocumentExtractionException exception) {
            log.warn("Extraction impossible pour le document {} : {}",
                    document.getId(), exception.getMessage());
            cleanupVectors(notebook, document);
            fail(document, EXTRACTION_FAILED, exception.getMessage());
        } catch (EmbeddingException exception) {
            log.warn("Embeddings impossibles pour le document {} : {}",
                    document.getId(), exception.getMessage());
            cleanupVectors(notebook, document);
            fail(document, ErrorCode.AI_PROVIDER_ERROR.name(), exception.getMessage());
        } catch (VectorStoreException exception) {
            log.error("Indexation Chroma impossible pour le document {}", document.getId(), exception);
            cleanupVectors(notebook, document);
            fail(document, VECTOR_INDEXING_FAILED,
                    "L'index vectoriel est indisponible. Verifiez ChromaDB puis relancez la reindexation.");
        } catch (Exception exception) {
            log.error("Traitement impossible pour le document {}", document.getId(), exception);
            cleanupVectors(notebook, document);
            fail(document, PROCESSING_FAILED,
                    "Le traitement du document a echoue. Reessayez la reindexation.");
        }
    }

    private boolean ensureCompatibleFingerprint(Notebook notebook) {
        String current = fingerprint.value();
        String existing = notebook.getEmbeddingFingerprint();
        if (existing == null) {
            notebook.markEmbeddingFingerprint(current);
            notebookRepository.save(notebook);
            return true;
        }
        return existing.equals(current);
    }

    private void cleanupVectors(Notebook notebook, Document document) {
        if (notebook == null || document.getStoredFileId() == null) {
            return;
        }
        try {
            vectorStore.deleteDocument(notebook.getChromaCollection(), document.getId());
        } catch (RuntimeException exception) {
            log.warn("Nettoyage des vecteurs du document {} impossible : {}",
                    document.getId(), exception.getMessage());
        }
    }

    private void fail(Document document, String errorCode, String message) {
        try {
            document.markFailed(errorCode, message, clock.instant());
            documentRepository.save(document);
        } catch (Exception exception) {
            log.error("Impossible d'enregistrer l'echec du document {}", document.getId(), exception);
        }
    }

    /**
     * Publie l'evenement sans jamais faire echouer l'ingestion : un auditeur defaillant (graphe)
     * ne doit pas transformer un document pret en document en echec.
     */
    private void publishReady(Document document) {
        try {
            eventPublisher.publishEvent(
                    new DocumentReadyEvent(document.getNotebookId(), document.getId()));
        } catch (RuntimeException exception) {
            log.warn("Publication de l'evenement READY du document {} impossible : {}",
                    document.getId(), exception.getMessage());
        }
    }

    private static DocumentChunk toChunk(Document document, DocumentChunkDraft draft) {
        return new DocumentChunk(
                document.getNotebookId(),
                document.getId(),
                draft.chunkIndex(),
                draft.text(),
                draft.pageStart(),
                draft.pageEnd(),
                draft.charStart(),
                draft.charEnd(),
                draft.tokenCount(),
                draft.contentHash());
    }

    private List<VectorChunk> toVectorChunks(Document document,
                                             List<DocumentChunk> chunks,
                                             List<float[]> vectors) {
        List<VectorChunk> vectorChunks = new ArrayList<>(chunks.size());
        for (int index = 0; index < chunks.size(); index++) {
            DocumentChunk chunk = chunks.get(index);
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("notebookId", document.getNotebookId());
            metadata.put("documentId", document.getId());
            metadata.put("filename", document.getOriginalFilename());
            metadata.put("chunkIndex", chunk.getChunkIndex());
            metadata.put("contentHash", chunk.getContentHash());
            metadata.put("embeddingFingerprint", fingerprint.value());
            if (chunk.getPageStart() != null) {
                metadata.put("pageStart", chunk.getPageStart());
            }
            if (chunk.getPageEnd() != null) {
                metadata.put("pageEnd", chunk.getPageEnd());
            }
            vectorChunks.add(new VectorChunk(
                    chunk.getId(), vectors.get(index), chunk.getText(), metadata));
        }
        return vectorChunks;
    }
}
