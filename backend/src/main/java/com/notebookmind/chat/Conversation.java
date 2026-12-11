package com.notebookmind.chat;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.Objects;

/**
 * Conversation rattachee a un notebook et a son proprietaire.
 *
 * <p>L'identifiant est genere cote application afin de pouvoir construire immediatement les
 * messages associes. Le titre est derive de la premiere question si le client n'en fournit pas.</p>
 */
@Document(collection = "conversations")
@CompoundIndex(name = "notebook_updated", def = "{'notebookId': 1, 'updatedAt': -1}")
@CompoundIndex(name = "owner_updated", def = "{'ownerId': 1, 'updatedAt': -1}")
public class Conversation {

    public static final int MAX_TITLE_LENGTH = 120;
    public static final String DEFAULT_TITLE = "Nouvelle conversation";

    @Id
    private String id;

    @Indexed
    private String notebookId;

    @Indexed
    private String ownerId;

    private String title;

    private int messageCount;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** Constructeur requis par Spring Data MongoDB. */
    protected Conversation() {
    }

    public Conversation(String notebookId, String ownerId, String title) {
        this.id = new ObjectId().toHexString();
        this.notebookId = Objects.requireNonNull(notebookId, "notebookId");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.title = normalizeTitle(title);
        this.messageCount = 0;
    }

    public void applyTitle(String newTitle) {
        this.title = normalizeTitle(newTitle);
    }

    private static String normalizeTitle(String title) {
        if (title == null) {
            return DEFAULT_TITLE;
        }
        String normalized = title.strip();
        if (normalized.isEmpty()) {
            return DEFAULT_TITLE;
        }
        if (normalized.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException(
                    "Le titre de la conversation ne peut pas depasser " + MAX_TITLE_LENGTH
                            + " caracteres.");
        }
        return normalized;
    }

    public String getId() {
        return id;
    }

    public String getNotebookId() {
        return notebookId;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getTitle() {
        return title;
    }

    public int getMessageCount() {
        return messageCount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
