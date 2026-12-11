package com.notebookmind.chat;

import com.notebookmind.chat.dto.AskQuestionRequest;
import com.notebookmind.chat.dto.CreateConversationRequest;
import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ConflictException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.error.NotFoundException;
import com.notebookmind.notebook.NotebookService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Cycle de vie des conversations et soumission idempotente des questions.
 *
 * <p>L'isolation est verifiee a chaque appel : un notebook ou une conversation appartenant a un
 * autre compte est traite comme inexistant (404). La question utilisateur et le message assistant
 * en attente sont crees ensemble ; l'index unique partiel
 * {@code conversationId + clientRequestId} garantit qu'un rejeu ne cree pas de doublon, meme en
 * cas de concurrence.</p>
 */
@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);
    private static final int AUTO_TITLE_LENGTH = 60;

    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final NotebookService notebookService;
    private final ChatDispatchService dispatcher;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public ConversationService(ConversationRepository conversationRepository,
                               ConversationMessageRepository messageRepository,
                               NotebookService notebookService,
                               ChatDispatchService dispatcher,
                               MongoTemplate mongoTemplate,
                               Clock clock) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.notebookService = notebookService;
        this.dispatcher = dispatcher;
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    public Conversation create(String ownerId, String notebookId, CreateConversationRequest request) {
        notebookService.requireOwned(ownerId, notebookId);
        String title = request == null ? null : request.title();
        return conversationRepository.save(new Conversation(notebookId, ownerId, title));
    }

    public Page<Conversation> list(String ownerId, String notebookId, Pageable pageable) {
        notebookService.requireOwned(ownerId, notebookId);
        return conversationRepository.findByNotebookIdAndOwnerId(notebookId, ownerId, pageable);
    }

    public Conversation requireOwned(String ownerId, String notebookId, String conversationId) {
        notebookService.requireOwned(ownerId, notebookId);
        return conversationRepository
                .findByIdAndNotebookIdAndOwnerId(conversationId, notebookId, ownerId)
                .orElseThrow(ConversationService::conversationNotFound);
    }

    public Conversation requireOwned(String ownerId, String conversationId) {
        return conversationRepository.findByIdAndOwnerId(conversationId, ownerId)
                .orElseThrow(ConversationService::conversationNotFound);
    }

    public void delete(String ownerId, String notebookId, String conversationId) {
        Conversation conversation = requireOwned(ownerId, notebookId, conversationId);
        messageRepository.deleteByConversationIdAndOwnerId(conversationId, ownerId);
        conversationRepository.delete(conversation);
    }

    public Page<ConversationMessage> messages(String ownerId,
                                              String conversationId,
                                              Pageable pageable) {
        requireOwned(ownerId, conversationId);
        return messageRepository.findByConversationIdAndOwnerId(conversationId, ownerId, pageable);
    }

    public ConversationMessage requireMessage(String ownerId,
                                              String conversationId,
                                              String messageId) {
        requireOwned(ownerId, conversationId);
        return messageRepository.findByIdAndConversationIdAndOwnerId(messageId, conversationId, ownerId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.MESSAGE_NOT_FOUND, "Message introuvable."));
    }

    /**
     * Variante utilisant l'identifiant de conversation seul : le notebook est deduit de la
     * conversation deja verifiee comme appartenant au compte.
     */
    public AskOutcome ask(String ownerId, String conversationId, AskQuestionRequest request) {
        Conversation conversation = requireOwned(ownerId, conversationId);
        return ask(ownerId, conversation.getNotebookId(), conversationId, request);
    }

    /**
     * Enregistre la question et cree le message assistant en attente, puis soumet le traitement
     * asynchrone.
     *
     * <p>Seul le mode {@code RAG} est disponible a cette etape. Les modes {@code GRAPH_RAG} et
     * {@code HYBRID} sont refuses explicitement au lieu de renvoyer une reponse non fondee.</p>
     */
    public AskOutcome ask(String ownerId,
                          String notebookId,
                          String conversationId,
                          AskQuestionRequest request) {
        notebookService.requireOwned(ownerId, notebookId);
        Conversation conversation = requireOwned(ownerId, notebookId, conversationId);

        if (request.mode() != ChatMode.RAG) {
            throw new AppException(
                    ErrorCode.VALIDATION_FAILED,
                    "Le mode " + request.mode() + " n'est pas encore disponible. "
                            + "Utilisez le mode RAG.");
        }

        String clientRequestId = normalizeClientRequestId(request.clientRequestId());
        Optional<ConversationMessage> existingQuestion =
                messageRepository.findByConversationIdAndClientRequestId(
                        conversationId, clientRequestId);
        if (existingQuestion.isPresent()) {
            return replay(conversation, existingQuestion.get());
        }

        Instant now = clock.instant();
        String questionText = request.question().strip();
        ConversationMessage question = ConversationMessage.user(
                conversationId, notebookId, ownerId, questionText,
                request.mode(), clientRequestId);
        ConversationMessage answer = ConversationMessage.assistant(
                conversationId, notebookId, ownerId, request.mode(), question.getId());

        try {
            messageRepository.save(question);
        } catch (DuplicateKeyException exception) {
            // Rejeu concurrent : la premiere requete a insere la question entre-temps.
            ConversationMessage concurrent = messageRepository
                    .findByConversationIdAndClientRequestId(conversationId, clientRequestId)
                    .orElseThrow(() -> exception);
            return replay(conversation, concurrent);
        }

        boolean answerSaved = false;
        try {
            messageRepository.save(answer);
            answerSaved = true;
            recordAsk(conversation.getId(), ownerId, questionText, now);
        } catch (RuntimeException exception) {
            if (answerSaved) {
                deleteQuietly(answer.getId());
            }
            deleteQuietly(question.getId());
            throw exception;
        }

        Conversation refreshed = conversationRepository
                .findByIdAndNotebookIdAndOwnerId(conversationId, notebookId, ownerId)
                .orElse(conversation);
        dispatcher.submit(answer.getId());
        return new AskOutcome(refreshed, question, answer, false);
    }

    /**
     * Met a jour le compteur et, pour la premiere question, derive un titre lisible.
     */
    private void recordAsk(String conversationId, String ownerId, String question, Instant now) {
        Query firstQuestion = Query.query(Criteria.where("_id").is(conversationId)
                .and("ownerId").is(ownerId)
                .and("messageCount").is(0)
                .and("title").is(Conversation.DEFAULT_TITLE));
        Update withTitle = new Update()
                .set("title", deriveTitle(question))
                .inc("messageCount", 2)
                .set("updatedAt", now);

        Conversation updated = mongoTemplate.findAndModify(
                firstQuestion,
                withTitle,
                FindAndModifyOptions.options().returnNew(true),
                Conversation.class);
        if (updated != null) {
            return;
        }

        long matched = mongoTemplate.updateFirst(
                Query.query(Criteria.where("_id").is(conversationId).and("ownerId").is(ownerId)),
                new Update().inc("messageCount", 2).set("updatedAt", now),
                Conversation.class).getMatchedCount();
        if (matched == 0) {
            throw conversationNotFound();
        }
    }

    private AskOutcome replay(Conversation conversation, ConversationMessage question) {
        ConversationMessage answer = messageRepository.findByReplyToMessageId(question.getId())
                .orElseThrow(() -> new ConflictException(
                        ErrorCode.CONVERSATION_BUSY,
                        "Cette question est en cours de traitement. Reessayez dans un instant."));
        return new AskOutcome(conversation, question, answer, true);
    }

    private void deleteQuietly(String messageId) {
        try {
            messageRepository.deleteById(messageId);
        } catch (RuntimeException exception) {
            log.warn("Impossible de supprimer le message {} apres echec de soumission.",
                    messageId, exception);
        }
    }

    private static String normalizeClientRequestId(String value) {
        if (value == null || value.isBlank()) {
            return UUID.randomUUID().toString();
        }
        return value.strip();
    }

    static String deriveTitle(String question) {
        String normalized = question == null ? "" : question.strip().replaceAll("\\s+", " ");
        if (normalized.isEmpty()) {
            return Conversation.DEFAULT_TITLE;
        }
        if (normalized.length() <= AUTO_TITLE_LENGTH) {
            return normalized;
        }
        return normalized.substring(0, AUTO_TITLE_LENGTH).strip() + "...";
    }

    private static NotFoundException conversationNotFound() {
        return new NotFoundException(
                ErrorCode.CONVERSATION_NOT_FOUND, "Conversation introuvable.");
    }

    /**
     * Resultat d'une soumission : conversation a jour, question, message assistant a poller.
     */
    public record AskOutcome(
            Conversation conversation,
            ConversationMessage question,
            ConversationMessage answer,
            boolean replayed
    ) {
    }
}
