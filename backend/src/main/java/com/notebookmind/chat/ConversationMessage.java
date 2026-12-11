package com.notebookmind.chat;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Message d'une conversation.
 *
 * <p>Un message utilisateur est cree directement {@code COMPLETED} et porte un
 * {@code clientRequestId} unique par conversation : un rejeu de la meme requete renvoie le
 * message existant au lieu de creer un doublon. Un message assistant est cree {@code PENDING} et
 * reference la question par {@code replyToMessageId}.</p>
 *
 * <p>Les index uniques sont partiels : les champs valent {@code null} sur le role qui ne les
 * utilise pas, et MongoDB ignorerait ces documents avec un index unique classique.</p>
 */
@Document(collection = "messages")
@CompoundIndex(name = "conversation_created", def = "{'conversationId': 1, 'createdAt': 1}")
@CompoundIndex(name = "conversation_client_request_unique",
        def = "{'conversationId': 1, 'clientRequestId': 1}",
        unique = true,
        partialFilter = "{'clientRequestId': {'$type': 'string'}}")
@CompoundIndex(name = "reply_to_unique",
        def = "{'replyToMessageId': 1}",
        unique = true,
        partialFilter = "{'replyToMessageId': {'$type': 'string'}}")
public class ConversationMessage {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;

    @Id
    private String id;

    @Indexed
    private String conversationId;

    @Indexed
    private String notebookId;

    private String ownerId;

    private MessageRole role;

    @Indexed
    private MessageStatus status;

    private ChatMode mode;

    private String content;

    private String clientRequestId;

    private String replyToMessageId;

    private List<Source> sources = new ArrayList<>();

    private Boolean grounded;

    private String model;

    private Integer promptTokens;

    private Integer completionTokens;

    private String errorCode;

    private String errorMessage;

    private Instant processingStartedAt;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    private Instant completedAt;

    /** Constructeur requis par Spring Data MongoDB. */
    protected ConversationMessage() {
    }

    private ConversationMessage(String conversationId,
                                String notebookId,
                                String ownerId,
                                MessageRole role,
                                MessageStatus status,
                                ChatMode mode,
                                String content,
                                String clientRequestId,
                                String replyToMessageId) {
        this.id = new ObjectId().toHexString();
        this.conversationId = Objects.requireNonNull(conversationId, "conversationId");
        this.notebookId = Objects.requireNonNull(notebookId, "notebookId");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.role = Objects.requireNonNull(role, "role");
        this.status = Objects.requireNonNull(status, "status");
        this.mode = Objects.requireNonNull(mode, "mode");
        this.content = content;
        this.clientRequestId = clientRequestId;
        this.replyToMessageId = replyToMessageId;
    }

    public static ConversationMessage user(String conversationId,
                                           String notebookId,
                                           String ownerId,
                                           String content,
                                           ChatMode mode,
                                           String clientRequestId) {
        return new ConversationMessage(
                conversationId, notebookId, ownerId,
                MessageRole.USER, MessageStatus.COMPLETED, mode,
                content, clientRequestId, null);
    }

    public static ConversationMessage assistant(String conversationId,
                                                String notebookId,
                                                String ownerId,
                                                ChatMode mode,
                                                String replyToMessageId) {
        return new ConversationMessage(
                conversationId, notebookId, ownerId,
                MessageRole.ASSISTANT, MessageStatus.PENDING, mode,
                null, null, replyToMessageId);
    }

    public String getId() {
        return id;
    }

    public String getConversationId() {
        return conversationId;
    }

    public String getNotebookId() {
        return notebookId;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public MessageRole getRole() {
        return role;
    }

    public MessageStatus getStatus() {
        return status;
    }

    public ChatMode getMode() {
        return mode;
    }

    public String getContent() {
        return content;
    }

    public String getClientRequestId() {
        return clientRequestId;
    }

    public String getReplyToMessageId() {
        return replyToMessageId;
    }

    public List<Source> getSources() {
        return sources == null ? List.of() : List.copyOf(sources);
    }

    public Boolean getGrounded() {
        return grounded;
    }

    public String getModel() {
        return model;
    }

    public Integer getPromptTokens() {
        return promptTokens;
    }

    public Integer getCompletionTokens() {
        return completionTokens;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public Instant getProcessingStartedAt() {
        return processingStartedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    static String truncateError(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= MAX_ERROR_MESSAGE_LENGTH
                ? message
                : message.substring(0, MAX_ERROR_MESSAGE_LENGTH);
    }
}
