package com.notebookmind.notebook;

/**
 * Point d'extension appele avant la suppression d'un notebook.
 *
 * <p>Permet au module document de nettoyer ses donnees (chunks, GridFS) sans creer de dependance
 * circulaire entre les packages {@code notebook} et {@code document}. L'ordre est garanti :
 * tous les hooks s'executent avant la suppression du document notebook.</p>
 */
public interface NotebookCleanupHook {

    void beforeDelete(String ownerId, String notebookId);
}
