package com.notebookmind.chat.dto;

import com.notebookmind.chat.Conversation;

import java.time.Instant;

public record ConversationResponse(
        String id,
        String notebookId,
        String title,
        int messageCount,
        Instant createdAt,
        Instant updatedAt
) {

    public static ConversationResponse from(Conversation conversation) {
        return new ConversationResponse(
                conversation.getId(),
                conversation.getNotebookId(),
                conversation.getTitle(),
                conversation.getMessageCount(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt());
    }
}
