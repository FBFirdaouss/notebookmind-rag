package com.notebookmind.graph;

import com.notebookmind.common.config.AsyncConfig;
import com.notebookmind.notebook.GraphStatus;
import com.notebookmind.notebook.Notebook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

/**
 * Soumet une reconstruction du graphe a l'executeur IA, hors du pool HTTP.
 *
 * <p>Le statut passe immediatement a {@code INDEXING} pour que l'interface reste honnete pendant
 * l'attente dans la file. Si la file est saturee, il passe a {@code FAILED} : aucun notebook ne
 * reste bloque en {@code INDEXING} sans traitement.</p>
 */
@Service
public class GraphIndexingDispatcher {

    private static final Logger log = LoggerFactory.getLogger(GraphIndexingDispatcher.class);

    private final GraphIndexingService indexingService;
    private final MongoTemplate mongoTemplate;
    private final TaskExecutor executor;
    private final Clock clock;

    public GraphIndexingDispatcher(GraphIndexingService indexingService,
                                   MongoTemplate mongoTemplate,
                                   @Qualifier(AsyncConfig.AI_EXECUTOR) TaskExecutor executor,
                                   Clock clock) {
        this.indexingService = indexingService;
        this.mongoTemplate = mongoTemplate;
        this.executor = executor;
        this.clock = clock;
    }

    public void submit(String notebookId) {
        markStatus(notebookId, GraphStatus.INDEXING);
        try {
            executor.execute(() -> indexingService.indexNotebook(notebookId));
        } catch (TaskRejectedException exception) {
            log.error("File IA saturee : indexation du graphe {} non soumise.", notebookId);
            markStatus(notebookId, GraphStatus.FAILED);
        }
    }

    private void markStatus(String notebookId, GraphStatus status) {
        Instant now = clock.instant();
        mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(notebookId)),
                new Update().set("graphStatus", status).set("updatedAt", now),
                Notebook.class);
    }
}
