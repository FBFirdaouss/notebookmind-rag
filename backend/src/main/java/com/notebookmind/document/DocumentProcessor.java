package com.notebookmind.document;

import com.notebookmind.document.chunk.DocumentChunkDraft;
import com.notebookmind.document.chunk.DocumentChunker;
import com.notebookmind.document.extract.DocumentExtractionException;
import com.notebookmind.document.extract.DocumentExtractionService;
import com.notebookmind.document.extract.ExtractedDocument;
import com.notebookmind.document.upload.GridFsDocumentStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;

/**
 * Pipeline d'extraction et de decoupage, execute de facon synchrone a l'etape 4.
 *
 * <p>Les statuts intermediaires sont persistes pour que l'API de statut reste honnete, mais le
 * traitement est volontairement simple : pas de file de jobs tant que les embeddings ne sont pas
 * branches. A l'etape 5, cette logique sera appelee par le worker asynchrone.</p>
 */
@Service
public class DocumentProcessor {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessor.class);
    static final String EXTRACTION_FAILED = "DOCUMENT_EXTRACTION_FAILED";
    static final String PROCESSING_FAILED = "DOCUMENT_PROCESSING_FAILED";

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final GridFsDocumentStorage storage;
    private final DocumentExtractionService extractionService;
    private final DocumentChunker chunker;
    private final Clock clock;

    public DocumentProcessor(DocumentRepository documentRepository,
                             DocumentChunkRepository chunkRepository,
                             GridFsDocumentStorage storage,
                             DocumentExtractionService extractionService,
                             DocumentChunker chunker,
                             Clock clock) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.storage = storage;
        this.extractionService = extractionService;
        this.chunker = chunker;
        this.clock = clock;
    }

    /**
     * Extrait le texte, remplace les chunks existants et met a jour le statut final.
     *
     * <p>Les erreurs d'extraction sont converties en statut {@code FAILED} : le fichier reste
     * stocke et une reindexation est possible sans re-upload.</p>
     */
    public void process(Document document) {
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
            chunkRepository.saveAll(chunks);

            document.markChunked(extracted.pageCount(), chunks.size(), clock.instant());
            documentRepository.save(document);
            log.info("Document {} traite : {} page(s), {} chunk(s).",
                    document.getId(), extracted.pageCount(), chunks.size());
        } catch (DocumentExtractionException exception) {
            log.warn("Extraction impossible pour le document {} : {}",
                    document.getId(), exception.getMessage());
            fail(document, EXTRACTION_FAILED, exception.getMessage());
        } catch (Exception exception) {
            log.error("Traitement impossible pour le document {}", document.getId(), exception);
            fail(document, PROCESSING_FAILED,
                    "Le traitement du document a echoue. Reessayez la reindexation.");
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
}
