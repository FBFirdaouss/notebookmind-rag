package com.notebookmind.document;

import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ConflictException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.error.NotFoundException;
import com.notebookmind.document.upload.DocumentUploadValidator;
import com.notebookmind.document.upload.GridFsDocumentStorage;
import com.notebookmind.document.upload.ValidatedUpload;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookService;
import com.notebookmind.vectorstore.VectorStoreException;
import com.notebookmind.vectorstore.VectorStorePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Gestion des documents d'un notebook.
 *
 * <p>Le quota est reserve avant le stockage, puis libere si l'ecriture echoue. Un fichier
 * duplique (meme SHA-256 dans le notebook) est refuse avant toute consommation de place.</p>
 *
 * <p>Depuis l'etape 5, l'extraction et l'indexation sont asynchrones : la reponse d'upload est
 * immediate et le client suit l'avancement via {@code GET .../status}.</p>
 */
@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final Set<DocumentStatus> REINDEXABLE = EnumSet.of(
            DocumentStatus.CHUNKED,
            DocumentStatus.READY,
            DocumentStatus.FAILED,
            DocumentStatus.REINDEX_REQUIRED);

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final NotebookService notebookService;
    private final GridFsDocumentStorage storage;
    private final DocumentUploadValidator uploadValidator;
    private final DocumentIngestionDispatcher dispatcher;
    private final VectorStorePort vectorStore;
    private final MongoTemplate mongoTemplate;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    public DocumentService(DocumentRepository documentRepository,
                           DocumentChunkRepository chunkRepository,
                           NotebookService notebookService,
                           GridFsDocumentStorage storage,
                           DocumentUploadValidator uploadValidator,
                           DocumentIngestionDispatcher dispatcher,
                           VectorStorePort vectorStore,
                           MongoTemplate mongoTemplate,
                           ApplicationEventPublisher eventPublisher,
                           Clock clock) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.notebookService = notebookService;
        this.storage = storage;
        this.uploadValidator = uploadValidator;
        this.dispatcher = dispatcher;
        this.vectorStore = vectorStore;
        this.mongoTemplate = mongoTemplate;
        this.eventPublisher = eventPublisher;
        this.clock = clock;
    }

    public List<DocumentResponse> list(String ownerId, String notebookId) {
        notebookService.requireOwned(ownerId, notebookId);
        return documentRepository.findByNotebookIdAndOwnerIdOrderByCreatedAtAsc(notebookId, ownerId)
                .stream()
                .map(DocumentResponse::from)
                .toList();
    }

    public DocumentResponse get(String ownerId, String notebookId, String documentId) {
        return DocumentResponse.from(requireOwnedDocument(ownerId, notebookId, documentId));
    }

    public DocumentStatusResponse status(String ownerId, String notebookId, String documentId) {
        return DocumentStatusResponse.from(requireOwnedDocument(ownerId, notebookId, documentId));
    }

    public Document requireOwnedDocument(String ownerId, String notebookId, String documentId) {
        notebookService.requireOwned(ownerId, notebookId);
        return documentRepository.findByIdAndNotebookIdAndOwnerId(documentId, notebookId, ownerId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.DOCUMENT_NOT_FOUND, "Document introuvable."));
    }

    /**
     * Valide, stocke puis soumet le document a l'ingestion asynchrone.
     *
     * <p>La reponse contient le document a l'etat {@code UPLOADED}. Un echec d'extraction ou
     * d'embeddings sera visible via le statut {@code FAILED} ; le fichier reste disponible dans
     * GridFS et peut etre reindexe.</p>
     */
    public DocumentResponse upload(String ownerId, String notebookId, MultipartFile file) {
        notebookService.requireOwned(ownerId, notebookId);
        ValidatedUpload upload = uploadValidator.validate(file);

        if (documentRepository.existsByNotebookIdAndSha256(notebookId, upload.sha256())) {
            throw duplicateDocument();
        }

        notebookService.reserveDocumentSlot(ownerId, notebookId);

        Document document = new Document(
                notebookId,
                ownerId,
                upload.filename(),
                upload.mimeType(),
                upload.content().length,
                upload.sha256());
        String storedFileId = null;
        try {
            storedFileId = storage.store(
                    document.getId(),
                    notebookId,
                    ownerId,
                    upload.filename(),
                    upload.mimeType(),
                    upload.sha256(),
                    upload.content());
            document.attachStoredFile(storedFileId);
            document = documentRepository.save(document);
        } catch (DuplicateKeyException exception) {
            rollbackUpload(document, storedFileId, ownerId, notebookId);
            throw duplicateDocument();
        } catch (RuntimeException exception) {
            rollbackUpload(document, storedFileId, ownerId, notebookId);
            throw exception;
        }

        dispatcher.submit(document.getId());
        return DocumentResponse.from(document);
    }

    /**
     * Relance l'extraction, le chunking et l'indexation sans re-upload.
     *
     * <p>Le passage a {@code EXTRACTING} est atomique : deux clics simultanes ne lancent qu'un
     * seul traitement.</p>
     */
    public DocumentResponse reindex(String ownerId, String notebookId, String documentId) {
        requireOwnedDocument(ownerId, notebookId, documentId);
        Instant now = clock.instant();
        Query query = Query.query(Criteria.where("_id").is(documentId)
                .and("notebookId").is(notebookId)
                .and("ownerId").is(ownerId)
                .and("status").in(REINDEXABLE));
        Update update = new Update()
                .set("status", DocumentStatus.EXTRACTING)
                .set("processingStartedAt", now)
                .set("updatedAt", now)
                .unset("completedAt")
                .unset("errorCode")
                .unset("errorMessage");

        Document claimed = mongoTemplate.findAndModify(
                query, update, FindAndModifyOptions.options().returnNew(true), Document.class);
        if (claimed == null) {
            throw new ConflictException(
                    ErrorCode.DOCUMENT_BUSY,
                    "Le document est en cours de traitement. Attendez la fin avant de relancer.");
        }

        dispatcher.submit(documentId);
        return get(ownerId, notebookId, documentId);
    }

    /**
     * Supprime le document, ses vecteurs, ses chunks et son fichier GridFS, puis libere sa place.
     */
    public void delete(String ownerId, String notebookId, String documentId) {
        Notebook notebook = notebookService.requireOwned(ownerId, notebookId);
        Document document = documentRepository
                .findByIdAndNotebookIdAndOwnerId(documentId, notebookId, ownerId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.DOCUMENT_NOT_FOUND, "Document introuvable."));
        if (document.getStatus().isProcessing()) {
            throw new ConflictException(
                    ErrorCode.DOCUMENT_BUSY,
                    "Le document est en cours de traitement. Attendez la fin avant de le supprimer.");
        }

        try {
            vectorStore.deleteDocument(notebook.getChromaCollection(), documentId);
        } catch (VectorStoreException exception) {
            throw new AppException(
                    ErrorCode.SERVICE_UNAVAILABLE,
                    "L'index vectoriel est indisponible : le document n'a pas ete supprime. "
                            + "Verifiez ChromaDB puis reessayez.");
        }

        chunkRepository.deleteByNotebookIdAndDocumentId(notebookId, documentId);
        if (document.getStoredFileId() != null) {
            storage.delete(document.getStoredFileId());
        }
        documentRepository.delete(document);
        notebookService.releaseDocumentSlot(ownerId, notebookId);
        publishDeleted(notebookId, documentId);
    }

    /**
     * Previent l'indexeur du graphe sans bloquer la suppression : un echec de publication ne doit
     * pas laisser un document visible alors qu'il est deja efface.
     */
    private void publishDeleted(String notebookId, String documentId) {
        try {
            eventPublisher.publishEvent(new DocumentDeletedEvent(notebookId, documentId));
        } catch (RuntimeException exception) {
            log.warn("Publication de l'evenement de suppression du document {} impossible : {}",
                    documentId, exception.getMessage());
        }
    }

    private void rollbackUpload(Document document, String storedFileId, String ownerId, String notebookId) {
        if (storedFileId != null) {
            try {
                storage.delete(storedFileId);
            } catch (RuntimeException exception) {
                log.warn("Impossible de supprimer le fichier GridFS {} apres echec d'upload.",
                        storedFileId, exception);
            }
        }
        try {
            documentRepository.deleteById(document.getId());
        } catch (RuntimeException exception) {
            log.warn("Impossible de supprimer le document {} apres echec d'upload.",
                    document.getId(), exception);
        }
        notebookService.releaseDocumentSlot(ownerId, notebookId);
    }

    private static ConflictException duplicateDocument() {
        return new ConflictException(
                ErrorCode.DUPLICATE_DOCUMENT,
                "Ce document a deja ete importe dans ce notebook.");
    }
}
