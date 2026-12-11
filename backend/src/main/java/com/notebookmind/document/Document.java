package com.notebookmind.document;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;

import java.time.Instant;
import java.util.Objects;

/**
 * Document importe dans un notebook.
 *
 * <p>Le fichier original reste dans GridFS ({@code storedFileId}) : il permet une reindexation
 * sans nouvel upload. Le document porte l'empreinte SHA-256 utilisee pour detecter les doublons
 * au sein d'un meme notebook.</p>
 */
@org.springframework.data.mongodb.core.mapping.Document(collection = "documents")
@CompoundIndex(name = "notebook_created", def = "{'notebookId': 1, 'createdAt': 1}")
@CompoundIndex(name = "notebook_sha_unique", def = "{'notebookId': 1, 'sha256': 1}", unique = true)
public class Document {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;

    @Id
    private String id;

    @Indexed
    private String notebookId;

    @Indexed
    private String ownerId;

    private String storedFileId;

    private String originalFilename;

    private String mimeType;

    private long sizeBytes;

    private String sha256;

    private int pageCount;

    @Indexed
    private DocumentStatus status;

    private int chunkCount;

    private String errorCode;

    private String errorMessage;

    private Instant processingStartedAt;

    private Instant completedAt;

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** Constructeur requis par Spring Data MongoDB. */
    protected Document() {
    }

    public Document(String notebookId,
                    String ownerId,
                    String originalFilename,
                    String mimeType,
                    long sizeBytes,
                    String sha256) {
        this.id = new ObjectId().toHexString();
        this.notebookId = Objects.requireNonNull(notebookId, "notebookId");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.originalFilename = Objects.requireNonNull(originalFilename, "originalFilename");
        this.mimeType = Objects.requireNonNull(mimeType, "mimeType");
        this.sizeBytes = sizeBytes;
        this.sha256 = Objects.requireNonNull(sha256, "sha256");
        this.pageCount = 0;
        this.chunkCount = 0;
        this.status = DocumentStatus.UPLOADED;
    }

    public void attachStoredFile(String storedFileId) {
        this.storedFileId = Objects.requireNonNull(storedFileId, "storedFileId");
    }

    public void markExtracting(Instant now) {
        this.status = DocumentStatus.EXTRACTING;
        this.processingStartedAt = now;
        clearError();
    }

    public void markChunking() {
        this.status = DocumentStatus.CHUNKING;
    }

    public void markChunked(int pageCount, int chunkCount, Instant now) {
        this.status = DocumentStatus.CHUNKED;
        this.pageCount = pageCount;
        this.chunkCount = chunkCount;
        this.completedAt = now;
        clearError();
    }

    public void markEmbedding() {
        this.status = DocumentStatus.EMBEDDING;
        this.completedAt = null;
        clearError();
    }

    public void markIndexingVectors() {
        this.status = DocumentStatus.INDEXING_VECTORS;
        this.completedAt = null;
    }

    public void markReady(Instant now) {
        this.status = DocumentStatus.READY;
        this.completedAt = now;
        clearError();
    }

    public void markFailed(String errorCode, String errorMessage, Instant now) {
        this.status = DocumentStatus.FAILED;
        this.errorCode = errorCode;
        this.errorMessage = truncate(errorMessage);
        this.completedAt = now;
    }

    public void markReindexRequired(String reason, Instant now) {
        this.status = DocumentStatus.REINDEX_REQUIRED;
        this.errorCode = "DOCUMENT_INTERRUPTED";
        this.errorMessage = truncate(reason);
        this.completedAt = now;
    }

    public void markReindexing(Instant now) {
        this.status = DocumentStatus.EXTRACTING;
        this.processingStartedAt = now;
        this.completedAt = null;
        clearError();
    }

    private void clearError() {
        this.errorCode = null;
        this.errorMessage = null;
    }

    private static String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= MAX_ERROR_MESSAGE_LENGTH
                ? message
                : message.substring(0, MAX_ERROR_MESSAGE_LENGTH);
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

    public String getStoredFileId() {
        return storedFileId;
    }

    public String getOriginalFilename() {
        return originalFilename;
    }

    public String getMimeType() {
        return mimeType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getSha256() {
        return sha256;
    }

    public int getPageCount() {
        return pageCount;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public int getChunkCount() {
        return chunkCount;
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

    public Instant getCompletedAt() {
        return completedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
