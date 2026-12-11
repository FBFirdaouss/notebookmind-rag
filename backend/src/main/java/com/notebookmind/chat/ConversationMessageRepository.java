package com.notebookmind.chat;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ConversationMessageRepository extends MongoRepository<ConversationMessage, String> {

    Optional<ConversationMessage> findByConversationIdAndClientRequestId(String conversationId,
                                                                         String clientRequestId);

    Optional<ConversationMessage> findByReplyToMessageId(String replyToMessageId);

    Optional<ConversationMessage> findByIdAndConversationIdAndOwnerId(String id,
                                                                      String conversationId,
                                                                      String ownerId);

    Page<ConversationMessage> findByConversationIdAndOwnerId(String conversationId,
                                                             String ownerId,
                                                             Pageable pageable);

    List<ConversationMessage> findByConversationIdAndOwnerIdAndStatusAndCreatedAtLessThan(
            String conversationId,
            String ownerId,
            MessageStatus status,
            Instant createdAt,
            Pageable pageable);

    long countByConversationId(String conversationId);

    long countByNotebookId(String notebookId);

    void deleteByConversationIdAndOwnerId(String conversationId, String ownerId);

    void deleteByNotebookIdAndOwnerId(String notebookId, String ownerId);
}
