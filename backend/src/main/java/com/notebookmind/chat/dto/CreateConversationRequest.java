package com.notebookmind.chat.dto;

import jakarta.validation.constraints.Size;

/**
 * Creation d'une conversation. Le titre est optionnel : s'il est absent, il sera derive de la
 * premiere question.
 */
public record CreateConversationRequest(
        @Size(max = 120) String title
) {
}
