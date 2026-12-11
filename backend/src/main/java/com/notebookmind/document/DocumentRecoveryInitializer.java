package com.notebookmind.document;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.EnumSet;
import java.util.Set;

/**
 * Marque comme {@code REINDEX_REQUIRED} les documents interrompus par un arret du serveur.
 *
 * <p>Evite qu'un document reste indefiniment en {@code EXTRACTING} ou {@code CHUNKING} apres
 * un crash : l'utilisateur peut relancer la reindexation sans re-upload.</p>
 */
@Component
public class DocumentRecoveryInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DocumentRecoveryInitializer.class);
    private static final Set<DocumentStatus> INTERRUPTED = EnumSet.of(
            DocumentStatus.UPLOADED,
            DocumentStatus.VALIDATING,
            DocumentStatus.EXTRACTING,
            DocumentStatus.CHUNKING,
            DocumentStatus.CHUNKED,
            DocumentStatus.EMBEDDING,
            DocumentStatus.INDEXING_VECTORS,
            DocumentStatus.EXTRACTING_GRAPH);

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public DocumentRecoveryInitializer(MongoTemplate mongoTemplate, Clock clock) {
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        Query query = Query.query(Criteria.where("status").in(INTERRUPTED));
        Update update = new Update()
                .set("status", DocumentStatus.REINDEX_REQUIRED)
                .set("errorCode", "DOCUMENT_INTERRUPTED")
                .set("errorMessage", "Traitement interrompu par un arret du serveur. Relancez la reindexation.")
                .set("completedAt", clock.instant())
                .set("updatedAt", clock.instant());
        long modified = mongoTemplate.updateMulti(query, update, Document.class).getModifiedCount();
        if (modified > 0) {
            log.warn("{} document(s) interrompu(s) marque(s) REINDEX_REQUIRED.", modified);
        }
    }
}
