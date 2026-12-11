package com.notebookmind.chat;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.embedding.EmbeddingException;
import com.notebookmind.graph.GraphEvidence;
import com.notebookmind.graph.GraphFact;
import com.notebookmind.graph.GraphRetrievalService;
import com.notebookmind.notebook.GraphStatus;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookRepository;
import com.notebookmind.rag.ChatTurn;
import com.notebookmind.rag.CitationValidator;
import com.notebookmind.rag.HybridEvidence;
import com.notebookmind.rag.HybridRetrievalService;
import com.notebookmind.rag.RagPromptBuilder;
import com.notebookmind.rag.RetrievedPassage;
import com.notebookmind.rag.VectorRetrievalService;
import com.notebookmind.vectorstore.VectorStoreException;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.output.TokenUsage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.LinkedList;
import java.util.List;

/**
 * Genere une reponse RAG fondee sur les chunks indexes du notebook.
 *
 * <p>Le message est revendique atomiquement ({@code PENDING -> RETRIEVING}) : deux executions
 * concurrentes ne peuvent pas produire deux reponses. Chaque etape intermediaire est persistee
 * pour que le polling reste honnete. En cas de reponse sans citation valide, une seule relance
 * stricte est effectuee, puis l'assistant refuse explicitement au lieu d'inventer.</p>
 *
 * <p>Les transitions terminales utilisent {@code updateFirst} filtre par statut : si le message a
 * ete supprime entre-temps (cascade notebook), il n'est jamais ressuscite.</p>
 */
@Service
public class RagChatProcessor {

    private static final Logger log = LoggerFactory.getLogger(RagChatProcessor.class);

    static final String INTERRUPTED = "CHAT_INTERRUPTED";
    static final String PROCESSING_FAILED = "CHAT_PROCESSING_FAILED";
    static final String VECTOR_STORE_UNAVAILABLE = "VECTOR_STORE_UNAVAILABLE";
    static final String CONTEXT_MISSING = "CHAT_CONTEXT_MISSING";
    private static final int MAX_HISTORY_CHARS = 8_000;
    private static final int MAX_EXCERPT_CHARS = 500;

    private final ConversationMessageRepository messageRepository;
    private final ConversationRepository conversationRepository;
    private final NotebookRepository notebookRepository;
    private final VectorRetrievalService retrievalService;
    private final GraphRetrievalService graphRetrievalService;
    private final HybridRetrievalService hybridRetrievalService;
    private final ObjectProvider<ChatModel> chatModels;
    private final MongoTemplate mongoTemplate;
    private final AppProperties properties;
    private final Clock clock;
    private final RagPromptBuilder promptBuilder = new RagPromptBuilder();
    private final CitationValidator citationValidator = new CitationValidator();

    public RagChatProcessor(ConversationMessageRepository messageRepository,
                            ConversationRepository conversationRepository,
                            NotebookRepository notebookRepository,
                            VectorRetrievalService retrievalService,
                            GraphRetrievalService graphRetrievalService,
                            HybridRetrievalService hybridRetrievalService,
                            ObjectProvider<ChatModel> chatModels,
                            MongoTemplate mongoTemplate,
                            AppProperties properties,
                            Clock clock) {
        this.messageRepository = messageRepository;
        this.conversationRepository = conversationRepository;
        this.notebookRepository = notebookRepository;
        this.retrievalService = retrievalService;
        this.graphRetrievalService = graphRetrievalService;
        this.hybridRetrievalService = hybridRetrievalService;
        this.chatModels = chatModels;
        this.mongoTemplate = mongoTemplate;
        this.properties = properties;
        this.clock = clock;
    }

    public void process(String assistantMessageId) {
        ConversationMessage loaded = messageRepository.findById(assistantMessageId).orElse(null);
        if (loaded == null
                || loaded.getRole() != MessageRole.ASSISTANT
                || loaded.getStatus() != MessageStatus.PENDING) {
            return;
        }

        Instant now = clock.instant();
        ConversationMessage assistant = claim(assistantMessageId, now);
        if (assistant == null) {
            return;
        }

        try {
            Conversation conversation = conversationRepository.findById(assistant.getConversationId())
                    .orElse(null);
            ConversationMessage question = assistant.getReplyToMessageId() == null
                    ? null
                    : messageRepository.findById(assistant.getReplyToMessageId()).orElse(null);
            if (conversation == null || question == null) {
                fail(assistant.getId(), CONTEXT_MISSING,
                        "La conversation ou la question associee n'existe plus.", now);
                return;
            }

            Notebook notebook = notebookRepository.findById(conversation.getNotebookId()).orElse(null);
            if (notebook == null) {
                fail(assistant.getId(), CONTEXT_MISSING,
                        "Le notebook associe a cette conversation n'existe plus.", now);
                return;
            }

            List<RetrievedPassage> passages;
            List<GraphFact> graphFacts = List.of();
            boolean graphMode = assistant.getMode() == ChatMode.GRAPH_RAG;
            boolean hybridMode = assistant.getMode() == ChatMode.HYBRID;
            if (graphMode) {
                if (notebook.getGraphStatus() != GraphStatus.INDEXED) {
                    fail(assistant.getId(), ErrorCode.GRAPH_NOT_INDEXED.name(),
                            "Le graphe de connaissances de ce notebook n'est pas pret. "
                                    + "Lancez la reindexation du graphe puis reessayez.", now);
                    return;
                }
                GraphEvidence evidence =
                        graphRetrievalService.retrieve(notebook, question.getContent());
                if (evidence.isEmpty()) {
                    finish(assistant.getId(), MessageStatus.COMPLETED, RagPromptBuilder.NO_ANSWER,
                            List.of(), false, null, null, null, now);
                    return;
                }
                passages = evidence.passages();
                graphFacts = evidence.facts();
            } else if (hybridMode) {
                HybridEvidence evidence =
                        hybridRetrievalService.retrieve(notebook, question.getContent());
                if (evidence.isEmpty()) {
                    finish(assistant.getId(), MessageStatus.COMPLETED, RagPromptBuilder.NO_ANSWER,
                            List.of(), false, null, null, null, now);
                    return;
                }
                passages = evidence.passages();
                graphFacts = evidence.facts();
            } else {
                passages = retrievalService.retrieve(notebook, question.getContent());
                if (passages.isEmpty()) {
                    finish(assistant.getId(), MessageStatus.COMPLETED, RagPromptBuilder.NO_ANSWER,
                            List.of(), false, null, null, null, now);
                    return;
                }
            }
            boolean graphContext = graphMode || hybridMode;

            markGenerating(assistant.getId(), now);

            ChatModel model = chatModels.getIfAvailable();
            if (model == null) {
                fail(assistant.getId(), ErrorCode.AI_PROVIDER_ERROR.name(),
                        "La cle API Gemini n'est pas configuree : impossible de generer une reponse.",
                        now);
                return;
            }

            List<ChatTurn> history = history(question);
            ChatResponse response = model.chat(ChatRequest.builder()
                    .messages(graphContext
                            ? promptBuilder.buildGraph(
                                    question.getContent(), passages, graphFacts, history)
                            : promptBuilder.build(question.getContent(), passages, history))
                    .build());
            CitationValidator.CitationValidation validation =
                    citationValidator.validate(answerText(response), passages.size());

            if (!validation.grounded()) {
                log.info("Message {} : aucune citation valide, relance stricte unique.",
                        assistant.getId());
                response = model.chat(ChatRequest.builder()
                        .messages(graphContext
                                ? promptBuilder.buildGraphRetry(
                                        question.getContent(), passages, graphFacts, history)
                                : promptBuilder.buildRetry(
                                        question.getContent(), passages, history))
                        .build());
                validation = citationValidator.validate(answerText(response), passages.size());
            }

            String modelName = properties.ai().chat().model();
            TokenUsage usage = response == null ? null : response.tokenUsage();
            Integer promptTokens = usage == null ? null : usage.inputTokenCount();
            Integer completionTokens = usage == null ? null : usage.outputTokenCount();

            if (!validation.grounded()) {
                finish(assistant.getId(), MessageStatus.COMPLETED, RagPromptBuilder.NO_ANSWER,
                        List.of(), false, modelName, promptTokens, completionTokens, now);
                return;
            }

            finish(assistant.getId(), MessageStatus.COMPLETED, validation.answer(),
                    toSources(validation.citedSources(), passages),
                    true, modelName, promptTokens, completionTokens, now);
        } catch (EmbeddingException exception) {
            log.warn("Embeddings impossibles pour la question du message {} : {}",
                    assistant.getId(), exception.getMessage());
            fail(assistant.getId(), ErrorCode.AI_PROVIDER_ERROR.name(), exception.getMessage(), now);
        } catch (VectorStoreException exception) {
            log.error("Recherche vectorielle impossible pour le message {}",
                    assistant.getId(), exception);
            fail(assistant.getId(), VECTOR_STORE_UNAVAILABLE,
                    "L'index vectoriel est indisponible. Verifiez ChromaDB puis reessayez.", now);
        } catch (Exception exception) {
            log.error("Generation impossible pour le message {}", assistant.getId(), exception);
            fail(assistant.getId(), PROCESSING_FAILED,
                    "La generation de la reponse a echoue. Reessayez.", now);
        }
    }

    private ConversationMessage claim(String assistantMessageId, Instant now) {
        Query query = Query.query(Criteria.where("_id").is(assistantMessageId)
                .and("status").is(MessageStatus.PENDING));
        Update update = new Update()
                .set("status", MessageStatus.RETRIEVING)
                .set("processingStartedAt", now)
                .set("updatedAt", now);
        return mongoTemplate.findAndModify(
                query, update, FindAndModifyOptions.options().returnNew(true),
                ConversationMessage.class);
    }

    private void markGenerating(String assistantMessageId, Instant now) {
        mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(assistantMessageId)
                        .and("status").is(MessageStatus.RETRIEVING)),
                new Update().set("status", MessageStatus.GENERATING).set("updatedAt", now),
                ConversationMessage.class);
    }

    private void finish(String assistantMessageId,
                        MessageStatus status,
                        String answer,
                        List<Source> sources,
                        boolean grounded,
                        String modelName,
                        Integer promptTokens,
                        Integer completionTokens,
                        Instant now) {
        Update update = new Update()
                .set("status", status)
                .set("content", answer == null ? "" : answer)
                .set("sources", sources)
                .set("grounded", grounded)
                .set("completedAt", now)
                .set("updatedAt", now)
                .unset("errorCode")
                .unset("errorMessage");
        if (modelName != null) {
            update.set("model", modelName);
        }
        if (promptTokens != null) {
            update.set("promptTokens", promptTokens);
        }
        if (completionTokens != null) {
            update.set("completionTokens", completionTokens);
        }
        terminalUpdate(assistantMessageId, update);
    }

    private void fail(String assistantMessageId, String errorCode, String message, Instant now) {
        Update update = new Update()
                .set("status", MessageStatus.FAILED)
                .set("errorCode", errorCode)
                .set("errorMessage", ConversationMessage.truncateError(message))
                .set("completedAt", now)
                .set("updatedAt", now);
        terminalUpdate(assistantMessageId, update);
    }

    private void terminalUpdate(String assistantMessageId, Update update) {
        Query query = Query.query(Criteria.where("_id").is(assistantMessageId)
                .and("status").in(EnumSet.of(
                        MessageStatus.PENDING,
                        MessageStatus.RETRIEVING,
                        MessageStatus.GENERATING)));
        long modified = mongoTemplate.updateFirst(query, update, ConversationMessage.class)
                .getModifiedCount();
        if (modified == 0) {
            log.warn("Message {} absent ou deja terminal : mise a jour ignoree.", assistantMessageId);
        }
    }

    private List<ChatTurn> history(ConversationMessage question) {
        int limit = Math.max(1, properties.rag().historyTurns()) * 2;
        Instant before = question.getCreatedAt() == null ? clock.instant() : question.getCreatedAt();
        Pageable pageable = PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<ConversationMessage> previous = messageRepository
                .findByConversationIdAndOwnerIdAndStatusAndCreatedAtLessThan(
                        question.getConversationId(), question.getOwnerId(),
                        MessageStatus.COMPLETED, before, pageable);

        LinkedList<ChatTurn> turns = new LinkedList<>();
        int remaining = MAX_HISTORY_CHARS;
        for (ConversationMessage message : previous) {
            if (remaining <= 0 || message.getId().equals(question.getId())) {
                break;
            }
            String content = message.getContent();
            if (content == null || content.isBlank()) {
                continue;
            }
            int allowed = Math.min(content.length(), remaining);
            turns.addFirst(new ChatTurn(message.getRole().name(), content.substring(0, allowed)));
            remaining -= allowed;
        }
        return turns;
    }

    private static String answerText(ChatResponse response) {
        if (response == null || response.aiMessage() == null) {
            return "";
        }
        return response.aiMessage().text();
    }

    private static List<Source> toSources(List<Integer> citedSources,
                                          List<RetrievedPassage> passages) {
        return citedSources.stream()
                .filter(index -> index >= 1 && index <= passages.size())
                .map(index -> {
                    RetrievedPassage passage = passages.get(index - 1);
                    return new Source(
                            "[S" + index + "]",
                            passage.chunkId(),
                            passage.documentId(),
                            passage.filename(),
                            passage.pageStart(),
                            passage.pageEnd(),
                            excerpt(passage.text()),
                            passage.score());
                })
                .toList();
    }

    private static String excerpt(String text) {
        String normalized = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        return normalized.length() <= MAX_EXCERPT_CHARS
                ? normalized
                : normalized.substring(0, MAX_EXCERPT_CHARS) + "...";
    }
}
