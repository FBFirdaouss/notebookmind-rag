package com.notebookmind.vectorstore;

import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookCleanupHook;
import com.notebookmind.notebook.NotebookRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Vide la collection Chroma d'un notebook avant sa suppression.
 *
 * <p>Un echec Chroma n'empeche pas la suppression du notebook : la collection orpheline reste
 * reconstructible et ne contient aucune donnee metier exclusive.</p>
 */
@Component
public class VectorStoreNotebookCleanup implements NotebookCleanupHook {

    private static final Logger log = LoggerFactory.getLogger(VectorStoreNotebookCleanup.class);

    private final NotebookRepository notebookRepository;
    private final VectorStorePort vectorStore;

    public VectorStoreNotebookCleanup(NotebookRepository notebookRepository,
                                      VectorStorePort vectorStore) {
        this.notebookRepository = notebookRepository;
        this.vectorStore = vectorStore;
    }

    @Override
    public void beforeDelete(String ownerId, String notebookId) {
        Notebook notebook = notebookRepository.findByIdAndOwnerId(notebookId, ownerId).orElse(null);
        if (notebook == null) {
            return;
        }
        try {
            vectorStore.deleteCollection(notebook.getChromaCollection());
            log.info("Collection Chroma {} videe.", notebook.getChromaCollection());
        } catch (RuntimeException exception) {
            log.warn("Collection Chroma {} non supprimee : {}.",
                    notebook.getChromaCollection(), exception.getMessage());
        }
    }
}
