package com.notebookmind.document;

import com.notebookmind.document.upload.GridFsDocumentStorage;
import com.notebookmind.notebook.NotebookCleanupHook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Nettoyage des documents, chunks et fichiers GridFS lorsqu'un notebook est supprime.
 *
 * <p>Ne passe pas par {@code DocumentService} afin d'eviter une dependance circulaire
 * {@code notebook -> hook -> document -> notebook}. Aucune place n'est liberee : le notebook
 * disparait entierement.</p>
 */
@Component
public class DocumentNotebookCleanup implements NotebookCleanupHook {

    private static final Logger log = LoggerFactory.getLogger(DocumentNotebookCleanup.class);

    private final DocumentRepository documentRepository;
    private final DocumentChunkRepository chunkRepository;
    private final GridFsDocumentStorage storage;

    public DocumentNotebookCleanup(DocumentRepository documentRepository,
                                   DocumentChunkRepository chunkRepository,
                                   GridFsDocumentStorage storage) {
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.storage = storage;
    }

    @Override
    public void beforeDelete(String ownerId, String notebookId) {
        chunkRepository.deleteByNotebookId(notebookId);
        List<Document> documents = documentRepository
                .findByNotebookIdAndOwnerIdOrderByCreatedAtAsc(notebookId, ownerId);
        for (Document document : documents) {
            if (document.getStoredFileId() != null) {
                try {
                    storage.delete(document.getStoredFileId());
                } catch (RuntimeException exception) {
                    log.warn("Fichier GridFS {} non supprime pour le document {}.",
                            document.getStoredFileId(), document.getId(), exception);
                }
            }
        }
        documentRepository.deleteAll(documents);
        log.info("Notebook {} supprime : {} document(s) nettoye(s).", notebookId, documents.size());
    }
}
