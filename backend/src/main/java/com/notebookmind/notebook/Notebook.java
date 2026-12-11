package com.notebookmind.notebook;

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
 * Notebook : unite d'isolation metier.
 *
 * <p>Chaque notebook appartient a un seul utilisateur et porte son propre compteur de documents.
 * L'identifiant est genere cote application afin de deriver immediatement le nom de la collection
 * Chroma, stable et unique, sans second ecriture en base.</p>
 *
 * <p>Le quota de documents est gere par le service via une operation atomique
 * ({@code findOneAndUpdate}) et non par cette entite : plusieurs uploads concurrents ne doivent
 * jamais depasser la limite configuree.</p>
 */
@Document(collection = "notebooks")
@CompoundIndex(name = "owner_updated", def = "{'ownerId': 1, 'updatedAt': -1}")
public class Notebook {

    public static final int MAX_TITLE_LENGTH = 120;
    public static final int MAX_DESCRIPTION_LENGTH = 2000;
    private static final String CHROMA_COLLECTION_PREFIX = "nb_";

    @Id
    private String id;

    @Indexed
    private String ownerId;

    private String title;

    private String description;

    private int documentCount;

    @Indexed(unique = true)
    private String chromaCollection;

    private String embeddingFingerprint;

    private GraphStatus graphStatus;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** Constructeur requis par Spring Data MongoDB. */
    protected Notebook() {
    }

    public Notebook(String ownerId, String title, String description) {
        this.id = new ObjectId().toHexString();
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.title = normalizeTitle(title);
        this.description = normalizeDescription(description);
        this.documentCount = 0;
        this.chromaCollection = CHROMA_COLLECTION_PREFIX + id;
        this.graphStatus = GraphStatus.NOT_INDEXED;
    }

    /**
     * Met a jour le titre et/ou la description. Les valeurs {@code null} signifient "inchange".
     */
    public void applyUpdate(String newTitle, String newDescription) {
        if (newTitle != null) {
            this.title = normalizeTitle(newTitle);
        }
        if (newDescription != null) {
            this.description = normalizeDescription(newDescription);
        }
    }

    public void markEmbeddingFingerprint(String fingerprint) {
        this.embeddingFingerprint = fingerprint;
    }

    public void markGraphStatus(GraphStatus status) {
        this.graphStatus = Objects.requireNonNull(status, "status");
    }

    private static String normalizeTitle(String title) {
        String normalized = Objects.requireNonNull(title, "title").trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Le titre du notebook ne peut pas etre vide.");
        }
        if (normalized.length() > MAX_TITLE_LENGTH) {
            throw new IllegalArgumentException(
                    "Le titre du notebook ne peut pas depasser " + MAX_TITLE_LENGTH + " caracteres.");
        }
        return normalized;
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String normalized = description.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        if (normalized.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException(
                    "La description ne peut pas depasser " + MAX_DESCRIPTION_LENGTH + " caracteres.");
        }
        return normalized;
    }

    public String getId() {
        return id;
    }

    public String getOwnerId() {
        return ownerId;
    }

    public String getTitle() {
        return title;
    }

    public String getDescription() {
        return description;
    }

    public int getDocumentCount() {
        return documentCount;
    }

    public String getChromaCollection() {
        return chromaCollection;
    }

    public String getEmbeddingFingerprint() {
        return embeddingFingerprint;
    }

    public GraphStatus getGraphStatus() {
        // Les notebooks crees avant l'etape 7 n'ont pas le champ en base.
        return graphStatus == null ? GraphStatus.NOT_INDEXED : graphStatus;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
