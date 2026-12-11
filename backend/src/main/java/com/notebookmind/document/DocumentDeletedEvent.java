package com.notebookmind.document;

/**
 * Signale qu'un document a ete supprime d'un notebook.
 *
 * <p>Publie apres la suppression effective (vecteurs, chunks, fichier GridFS, document, quota).
 * L'auditeur du graphe peut ainsi declencher un reconstruit sans risquer de lire un document
 * encore present.</p>
 */
public record DocumentDeletedEvent(
        String notebookId,
        String documentId
) {
}
