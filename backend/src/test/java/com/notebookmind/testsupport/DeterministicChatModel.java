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
 * relance unique en cas de citation inventee et le refus lorsque le modele ne cite rien. Une
 * requete d'extraction de graphe (prompt systeme dedie) renvoie toujours un JSON valide et
 * stable, ce qui rend les tests GraphRAG reproductibles.</p>
 */
public final class DeterministicChatModel implements ChatModel {

    public enum Mode {
        GROUNDED,
        NO_CITATIONS,
        INVENTED_CITATION,
        GRAPH_JSON
    }

    /**
     * Graphe fixe. Le champ {@code chunk} vaut 1 : chaque lot d'extraction contient au moins un
     * chunk, et le modele n'a pas besoin de lire le contenu pour rester deterministe.
     */
    static final String GRAPH_RESPONSE = """
            {
              "entities": [
                {"name": "TCP", "type": "CONCEPT",
                 "description": "Protocole de transport fiable et oriente connexion.",
                 "aliases": ["Transmission Control Protocol"], "chunk": 1},
                {"name": "UDP", "type": "CONCEPT",
                 "description": "Protocole de transport sans connexion ni garantie de livraison.",
                 "aliases": [], "chunk": 1},
                {"name": "Ordre de livraison", "type": "CONCEPT",
                 "description": "Les octets arrivent dans l'ordre emis.",
                 "aliases": ["livraison ordonnee"], "chunk": 1},
                {"name": "Controle de congestion", "type": "PROCESS",
                 "description": "Ajuste le debit en fonction du reseau.",
                 "aliases": [], "chunk": 1}
              ],
              "relations": [
                {"source": "TCP", "target": "Ordre de livraison", "type": "GARANTIT",
                 "description": "TCP garantit une livraison ordonnee.", "chunk": 1},
                {"source": "TCP", "target": "Controle de congestion", "type": "UTILISE",
                 "description": "TCP controle la congestion du reseau.", "chunk": 1},
                {"source": "TCP", "target": "UDP", "type": "COMPARE_A",
                 "description": "TCP est fiable, UDP ne l'est pas.", "chunk": 1}
              ]
            }
            """;

    private static final String GRAPH_PROMPT_MARKER = "Tu construis un graphe de connaissances";

    private volatile Mode mode = Mode.GROUNDED;

    public void setMode(Mode mode) {
        this.mode = mode;
    }

    public void reset() {
        this.mode = Mode.GROUNDED;
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        if (isGraphExtraction(request)) {
            return respond(GRAPH_RESPONSE);
        }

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
            case GRAPH_JSON -> GRAPH_RESPONSE;
        };

        return respond(answer);
    }

    private static boolean isGraphExtraction(ChatRequest request) {
        return request.messages().stream()
                .filter(SystemMessage.class::isInstance)
                .map(SystemMessage.class::cast)
                .map(SystemMessage::text)
                .anyMatch(text -> text.contains(GRAPH_PROMPT_MARKER));
    }

    private static ChatResponse respond(String text) {
        return ChatResponse.builder()
                .aiMessage(new AiMessage(text))
                .tokenUsage(new TokenUsage(12, 24))
                .build();
    }
}
