package com.notebookmind.chat.dto;

import com.notebookmind.chat.ChatMode;
import com.notebookmind.chat.ConversationMessage;
import com.notebookmind.chat.MessageRole;
import com.notebookmind.chat.MessageStatus;
import com.notebookmind.chat.Source;

import java.time.Instant;
import java.util.List;

/**
 * Etat d'un message, concu pour le polling cote client.
 */
public record MessageResponse(
        String id,
        String conversationId,
        MessageRole role,
        MessageStatus status,
        boolean processing,
        ChatMode mode,
        String content,
        List<Source> sources,
        Boolean grounded,
        String clientRequestId,
        String replyToMessageId,
        String model,
        Integer promptTokens,
        Integer completionTokens,
        String errorCode,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        Instant completedAt
) {

    public static MessageResponse from(ConversationMessage message) {
        return new MessageResponse(
                message.getId(),
                message.getConversationId(),
                message.getRole(),
                message.getStatus(),
                message.getStatus().isProcessing(),
                message.getMode(),
                message.getContent(),
                message.getSources(),
                message.getGrounded(),
                message.getClientRequestId(),
                message.getReplyToMessageId(),
                message.getModel(),
                message.getPromptTokens(),
                message.getCompletionTokens(),
                message.getErrorCode(),
                message.getErrorMessage(),
                message.getCreatedAt(),
                message.getUpdatedAt(),
                message.getCompletedAt());
    }
}
