package com.notebookmind.graph;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.util.TextNormalizer;
import com.notebookmind.document.DocumentChunk;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Extrait entites et relations d'un lot de chunks via Gemini.
 *
 * <p>La reponse doit etre un JSON strict. Chaque mention porte le numero du chunk source
 * ({@code [C1]}...) afin de conserver une evidence verifiable. En cas de JSON invalide, une
 * seule relance de correction est tentee ; sinon l'indexation du graphe echoue proprement.</p>
 */
@Service
public class GraphExtractionService {

    private static final Logger log = LoggerFactory.getLogger(GraphExtractionService.class);
    private static final int MAX_NAME_LENGTH = 160;
    private static final int MAX_DESCRIPTION_LENGTH = 400;
    private static final int MAX_ALIASES = 8;
    private static final int MAX_ALIAS_LENGTH = 120;

    private static final String SYSTEM_PROMPT = """
            Tu construis un graphe de connaissances a partir de fragments de cours.
            Reponds UNIQUEMENT par un objet JSON valide, sans balise markdown, sans commentaire
            et sans texte avant ou apres le JSON.

            Schema exact :
            {
              "entities": [
                {"name": "...", "type": "CONCEPT", "description": "...",
                 "aliases": ["..."], "chunk": 1}
              ],
              "relations": [
                {"source": "...", "target": "...", "type": "UTILISE",
                 "description": "...", "chunk": 1}
              ]
            }

            Regles strictes :
            1. "chunk" est le numero du fragment source [C1], [C2], etc. Il est obligatoire.
            2. Types autorises : CONCEPT, DEFINITION, PERSON, ORGANIZATION, PLACE, EVENT,
               PROCESS, TOOL, OTHER.
            3. "type" d'une relation est un libelle court en majuscules, par exemple UTILISE,
               COMPOSE_DE, CAUSE, PRECEDE, COMPARE_A.
            4. N'extrais que des entites et relations explicitement presentes dans le texte.
               N'invente ni nom, ni fait, ni page.
            5. Les extremites d'une relation doivent designer des entites du meme fragment.
            6. Maximum 12 entites et 15 relations par fragment.
            7. Descriptions factuelles et courtes ; alias uniquement s'ils sont explicites.
            8. Si un fragment ne contient rien d'exploitable, ne produis rien pour lui.
            """;

    private final ObjectMapper objectMapper;
    private final AppProperties.Graph config;

    public GraphExtractionService(ObjectMapper objectMapper, AppProperties properties) {
        this.objectMapper = objectMapper;
        this.config = properties.graph();
    }

    /**
     * Analyse un lot de chunks (maximum {@code app.graph.chunk-batch-size}).
     *
     * @param filenames noms de fichiers indexes par documentId, pour contextualiser le prompt
     */
    public GraphBatch extract(ChatModel model,
                              List<DocumentChunk> chunks,
                              Map<String, String> filenames) {
        if (chunks == null || chunks.isEmpty()) {
            return new GraphBatch(List.of(), List.of());
        }
        List<ChatMessage> messages = buildMessages(chunks, filenames);
        GraphExtractionPayload payload = callAndParse(model, messages);
        return toObservations(payload, chunks);
    }

    private GraphExtractionPayload callAndParse(ChatModel model, List<ChatMessage> messages) {
        String raw = call(model, messages);
        try {
            return parse(raw);
        } catch (GraphExtractionException firstFailure) {
            log.warn("JSON de graphe invalide, relance de correction unique : {}",
                    firstFailure.getMessage());
            List<ChatMessage> retryMessages = new ArrayList<>(messages);
            if (raw != null && !raw.isBlank()) {
                retryMessages.add(new AiMessage(raw.strip()));
            }
            retryMessages.add(new UserMessage(
                    "Ta reponse precedente n'est pas un objet JSON valide. "
                            + "Renvoie uniquement le JSON conforme au schema, sans markdown."));
            String retryRaw = call(model, retryMessages);
            try {
                return parse(retryRaw);
            } catch (GraphExtractionException secondFailure) {
                throw new GraphExtractionException(
                        "Le modele n'a pas produit un JSON de graphe valide apres relance.",
                        secondFailure);
            }
        }
    }

    private String call(ChatModel model, List<ChatMessage> messages) {
        try {
            ChatResponse response = model.chat(ChatRequest.builder()
                    .messages(messages)
                    .build());
            if (response == null || response.aiMessage() == null) {
                return "";
            }
            return response.aiMessage().text();
        } catch (RuntimeException exception) {
            throw new GraphExtractionException(
                    "L'appel Gemini pour l'extraction du graphe a echoue.", exception);
        }
    }

    private GraphExtractionPayload parse(String raw) {
        String json = extractJsonObject(raw);
        if (json.isBlank()) {
            throw new GraphExtractionException("Reponse de graphe vide.");
        }
        try {
            return objectMapper.readValue(json, GraphExtractionPayload.class);
        } catch (JsonProcessingException exception) {
            throw new GraphExtractionException("JSON de graphe illisible.", exception);
        }
    }

    private static String extractJsonObject(String raw) {
        if (raw == null) {
            return "";
        }
        int start = raw.indexOf('{');
        int end = raw.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return "";
        }
        return raw.substring(start, end + 1);
    }

    private GraphBatch toObservations(GraphExtractionPayload payload,
                                      List<DocumentChunk> chunks) {
        List<GraphEntityObservation> entities = new ArrayList<>();
        List<GraphRelationObservation> relations = new ArrayList<>();
        Map<Integer, Integer> entityCounts = new HashMap<>();
        Map<Integer, Integer> relationCounts = new HashMap<>();

        for (GraphExtractionPayload.Entity entity : payload.entities()) {
            DocumentChunk chunk = chunkFor(chunks, entity.chunk());
            if (chunk == null || !validName(entity.name())) {
                continue;
            }
            int count = entityCounts.merge(entity.chunk(), 1, Integer::sum);
            if (count > config.maxEntitiesPerChunk()) {
                continue;
            }
            String name = truncate(TextNormalizer.toSingleLine(entity.name()), MAX_NAME_LENGTH);
            String description = truncate(
                    TextNormalizer.toSingleLine(entity.description()), MAX_DESCRIPTION_LENGTH);
            entities.add(new GraphEntityObservation(
                    name,
                    GraphEntityType.parse(entity.type()),
                    description,
                    sanitizeAliases(entity.aliases()),
                    chunk.getId(),
                    chunk.getDocumentId()));
        }

        for (GraphExtractionPayload.Relation relation : payload.relations()) {
            DocumentChunk chunk = chunkFor(chunks, relation.chunk());
            if (chunk == null
                    || !validName(relation.source())
                    || !validName(relation.target())) {
                continue;
            }
            String type = GraphRelationType.normalize(relation.type());
            if (type.isEmpty()) {
                continue;
            }
            String source = TextNormalizer.normalizeForMatching(relation.source());
            String target = TextNormalizer.normalizeForMatching(relation.target());
            if (source.isEmpty() || source.equals(target)) {
                continue;
            }
            int count = relationCounts.merge(relation.chunk(), 1, Integer::sum);
            if (count > config.maxRelationsPerChunk()) {
                continue;
            }
            relations.add(new GraphRelationObservation(
                    truncate(TextNormalizer.toSingleLine(relation.source()), MAX_NAME_LENGTH),
                    truncate(TextNormalizer.toSingleLine(relation.target()), MAX_NAME_LENGTH),
                    type,
                    truncate(TextNormalizer.toSingleLine(relation.description()),
                            MAX_DESCRIPTION_LENGTH),
                    chunk.getId(),
                    chunk.getDocumentId()));
        }
        return new GraphBatch(entities, relations);
    }

    private static DocumentChunk chunkFor(List<DocumentChunk> chunks, Integer index) {
        if (index == null || index < 1 || index > chunks.size()) {
            return null;
        }
        return chunks.get(index - 1);
    }

    private static boolean validName(String value) {
        return value != null && !value.isBlank();
    }

    private static List<String> sanitizeAliases(List<String> aliases) {
        if (aliases == null || aliases.isEmpty()) {
            return List.of();
        }
        return aliases.stream()
                .filter(alias -> alias != null && !alias.isBlank())
                .map(TextNormalizer::toSingleLine)
                .map(alias -> truncate(alias, MAX_ALIAS_LENGTH))
                .distinct()
                .limit(MAX_ALIASES)
                .toList();
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private List<ChatMessage> buildMessages(List<DocumentChunk> chunks,
                                            Map<String, String> filenames) {
        StringBuilder user = new StringBuilder();
        user.append("Fragments a analyser :\n\n");
        int charCount = 0;
        for (int index = 0; index < chunks.size(); index++) {
            DocumentChunk chunk = chunks.get(index);
            String filename = filenames.getOrDefault(chunk.getDocumentId(), "document");
            StringBuilder block = new StringBuilder();
            block.append("[C").append(index + 1).append("] fichier: ").append(filename);
            if (chunk.getPageStart() != null) {
                block.append(", page: ").append(chunk.getPageStart());
                if (chunk.getPageEnd() != null && !chunk.getPageEnd().equals(chunk.getPageStart())) {
                    block.append('-').append(chunk.getPageEnd());
                }
            } else {
                block.append(", page non disponible");
            }
            block.append('\n').append(chunk.getText()).append("\n\n");

            if (charCount + block.length() > config.maxCharsPerCall() && index > 0) {
                break;
            }
            user.append(block);
            charCount += block.length();
        }
        user.append("Renvoie uniquement l'objet JSON.");

        List<ChatMessage> messages = new ArrayList<>();
        messages.add(new SystemMessage(SYSTEM_PROMPT));
        messages.add(new UserMessage(user.toString()));
        return messages;
    }

    /**
     * Resultat brut d'un lot, avant resolution des entites.
     */
    public record GraphBatch(
            List<GraphEntityObservation> entities,
            List<GraphRelationObservation> relations
    ) {
    }
}
