package com.notebookmind.document;

import com.notebookmind.common.config.AsyncConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Soumet les ingestions a l'executeur dedie, hors du pool HTTP.
 *
 * <p>Si la file est saturee, le document passe en {@code REINDEX_REQUIRED} : l'upload reste
 * cree, mais l'utilisateur est informe qu'il doit relancer la reindexation. Aucun document ne
 * reste silencieusement bloque.</p>
 */
@Service
public class DocumentIngestionDispatcher {

    private static final Logger log = LoggerFactory.getLogger(DocumentIngestionDispatcher.class);

    private final DocumentProcessor processor;
    private final DocumentRepository documentRepository;
    private final TaskExecutor executor;

    public DocumentIngestionDispatcher(DocumentProcessor processor,
                                       DocumentRepository documentRepository,
                                       @Qualifier(AsyncConfig.INGESTION_EXECUTOR) TaskExecutor executor) {
        this.processor = processor;
        this.documentRepository = documentRepository;
        this.executor = executor;
    }

    public void submit(String documentId) {
        try {
            executor.execute(() -> processor.process(documentId));
        } catch (TaskRejectedException exception) {
            log.error("File d'ingestion saturee : document {} non traite.", documentId);
            documentRepository.findById(documentId).ifPresent(document -> {
                document.markReindexRequired(
                        "La file d'ingestion est saturee. Relancez la reindexation.", Instant.now());
                documentRepository.save(document);
            });
        }
    }
}
