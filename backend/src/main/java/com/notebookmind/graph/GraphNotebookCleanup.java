package com.notebookmind.graph;

import com.notebookmind.notebook.NotebookCleanupHook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Supprime noeuds et aretes lorsqu'un notebook est supprime.
 *
 * <p>Execute avec les autres hooks, avant la suppression du notebook. Un graphe orphelin
 * gaspillerait de l'espace et pourrait reapparaitre si un identifiant etait reutilise.</p>
 */
@Component
public class GraphNotebookCleanup implements NotebookCleanupHook {

    private static final Logger log = LoggerFactory.getLogger(GraphNotebookCleanup.class);

    private final GraphNodeRepository nodeRepository;
    private final GraphEdgeRepository edgeRepository;

    public GraphNotebookCleanup(GraphNodeRepository nodeRepository,
                                GraphEdgeRepository edgeRepository) {
        this.nodeRepository = nodeRepository;
        this.edgeRepository = edgeRepository;
    }

    @Override
    public void beforeDelete(String ownerId, String notebookId) {
        long edges = edgeRepository.countByNotebookId(notebookId);
        long nodes = nodeRepository.countByNotebookId(notebookId);
        edgeRepository.deleteByNotebookId(notebookId);
        nodeRepository.deleteByNotebookId(notebookId);
        if (nodes > 0 || edges > 0) {
            log.info("Graphe du notebook {} supprime : {} entite(s), {} relation(s).",
                    notebookId, nodes, edges);
        }
    }
}
