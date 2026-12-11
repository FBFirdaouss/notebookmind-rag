package com.notebookmind.testsupport;

import com.notebookmind.rag.RagPromptBuilder;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;

/**
 * Modele de chat deterministe pour les tests d'integration : aucun appel reseau.
 *
 * <p>Le comportement est pilote par {@link Mode} afin de verifier les citations valides, la
 * relance unique en cas de citation inventee et le refus lorsque le modele ne cite rien.</p>
 */
public final class DeterministicChatModel implements ChatModel {

    public enum Mode {
        GROUNDED,
        NO_CITATIONS,
        INVENTED_CITATION
    }

    private volatile Mode mode = Mode.GROUNDED;

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public void reset() {
        this.mode = Mode.GROUNDED;
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        boolean retry = request.messages().stream()
                .filter(SystemMessage.class::isInstance)
                .map(SystemMessage.class::cast)
                .map(SystemMessage::text)
                .anyMatch(text -> text.contains("Derniere chance"));

        String answer = switch (mode) {
            case GROUNDED -> "D'apres les documents fournis, la reponse est fondee [S1].";
            case NO_CITATIONS -> retry
                    ? RagPromptBuilder.NO_ANSWER
                    : "Voici une reponse qui ne cite aucune source.";
            case INVENTED_CITATION -> retry
                    ? "Reponse corrigee avec une source reelle [S1]."
                    : "Reponse appuyee sur une source inventee [S99].";
        };

        return ChatResponse.builder()
                .aiMessage(new AiMessage(answer))
                .tokenUsage(new TokenUsage(12, 24))
                .build();
    }
}
