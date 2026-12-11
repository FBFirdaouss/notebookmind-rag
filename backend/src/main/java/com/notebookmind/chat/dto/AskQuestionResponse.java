package com.notebookmind.chat.dto;

/**
 * Reponse d'une soumission de question : la question enregistree et le message assistant a
 * suivre par polling. {@code replayed} vaut vrai lorsque la requete etait un doublon
 * idempotent.
 */
public record AskQuestionResponse(
        ConversationResponse conversation,
        MessageResponse question,
        MessageResponse answer,
        boolean replayed
) {
}
