package com.notebookmind.chat;

/**
 * Cycle de vie d'un message assistant traite en asynchrone.
 *
 * <p>Les messages utilisateur sont crees directement {@link #COMPLETED}. Les messages assistant
 * suivent {@code PENDING -> RETRIEVING -> GENERATING -> COMPLETED | FAILED}.</p>
 */
public enum MessageStatus {
    PENDING,
    RETRIEVING,
    GENERATING,
    COMPLETED,
    FAILED;

    public boolean isProcessing() {
        return this == PENDING || this == RETRIEVING || this == GENERATING;
    }
}
