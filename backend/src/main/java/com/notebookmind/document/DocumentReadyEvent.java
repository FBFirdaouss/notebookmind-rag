package com.notebookmind.document;

/**
 * Signale qu'un document vient d'atteindre l'etat {@code READY}.
 *
 * <p>Publie apres la persistance du statut, afin que les auditeurs (indexation du graphe) ne
 * puissent jamais observer un document encore en cours. L'evenement ne transporte que les
 * identifiants : un auditeur relit l'etat courant en base.</p>
 */
public record DocumentReadyEvent(
        String notebookId,
        String documentId
) {
}
