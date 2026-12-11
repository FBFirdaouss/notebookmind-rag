package com.notebookmind.chat.dto;

import com.notebookmind.chat.ChatMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Question envoyee a une conversation.
 *
 * <p>{@code clientRequestId} rend la soumission idempotente : rejouer la meme valeur renvoie la
 * reponse deja creee. S'il est absent, le serveur en genere un, mais le client perd alors la
 * garantie anti-doublon en cas de retry reseau.</p>
 */
public record AskQuestionRequest(
        @NotBlank @Size(max = 4000) String question,
        @NotNull ChatMode mode,
        @Size(max = 100) String clientRequestId
) {
}
