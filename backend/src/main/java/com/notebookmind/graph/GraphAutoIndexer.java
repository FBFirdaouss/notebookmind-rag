package com.notebookmind.graph;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.document.DocumentDeletedEvent;
import com.notebookmind.document.DocumentReadyEvent;
import com.notebookmind.notebook.GraphStatus;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Maintient le graphe en coherence avec les documents du notebook.
 *
 * <p>Un document pret declenche un reconstruit complet. Une suppression aussi, mais uniquement si
 * un graphe existait deja : inutile de reconstruire un index absent. La reconstruction est
 * serialisee par notebook dans {@link GraphIndexingService}.</p>
 *
 * <p>L'auto-indexation est desactivee si {@code app.graph.auto-index=false} ou si le module est
 * desactive : l'utilisateur garde alors la main via {@code POST .../graph/reindex}.</p>
 */
@Component
public class GraphAutoIndexer {

    private static final Logger log = LoggerFactory.getLogger(GraphAutoIndexer.class);

    private final GraphIndexingDispatcher dispatcher;
    private final NotebookRepository notebookRepository;
    private final AppProperties.Graph config;

    public GraphAutoIndexer(GraphIndexingDispatcher dispatcher,
                            NotebookRepository notebookRepository,
                            AppProperties properties) {
        this.dispatcher = dispatcher;
        this.notebookRepository = notebookRepository;
        this.config = properties.graph();
    }

    @EventListener
    public void onDocumentReady(DocumentReadyEvent event) {
        if (!active()) {
            return;
        }
        log.debug("Document {} pret : planification du graphe pour {}.",
                event.documentId(), event.notebookId());
        dispatcher.submit(event.notebookId());
    }

    @EventListener
    public void onDocumentDeleted(DocumentDeletedEvent event) {
        if (!active()) {
            return;
        }
        Notebook notebook = notebookRepository.findById(event.notebookId()).orElse(null);
        if (notebook == null || notebook.getGraphStatus() == GraphStatus.NOT_INDEXED) {
            return;
        }
        log.debug("Document {} supprime : reconstruction du graphe de {}.",
                event.documentId(), event.notebookId());
        dispatcher.submit(event.notebookId());
    }

    private boolean active() {
        return config.enabled() && config.autoIndex();
    }
}
