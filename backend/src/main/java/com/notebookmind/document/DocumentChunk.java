package com.notebookmind.document;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Chunk de texte pret a etre vectorise.
 *
 * <p>Les pages sont reelles pour un PDF et nulles pour un DOCX (le format ne garantit pas de
 * pagination stable). Ne jamais inventer un numero de page : une citation DOCX s'appuie sur le
 * document et l'extrait, pas sur une page fictive.</p>
 */
@Document(collection = "chunks")
@CompoundIndex(name = "notebook_document_chunk_unique",
        def = "{'notebookId': 1, 'documentId': 1, 'chunkIndex': 1}",
        unique = true)
public class DocumentChunk {

    @Id
    private String id;

    @Indexed
    private String notebookId;

    @Indexed
    private String documentId;

    private int chunkIndex;

    private String text;

    private Integer pageStart;

    private Integer pageEnd;

    private int charStart;

    private int charEnd;

    private int tokenCount;

    private String contentHash;

    private String embeddingFingerprint;

    @CreatedDate
    private Instant createdAt;

    /** Constructeur requis par Spring Data MongoDB. */
    protected DocumentChunk() {
    }

    public DocumentChunk(String notebookId,
                         String documentId,
                         int chunkIndex,
                         String text,
                         Integer pageStart,
                         Integer pageEnd,
                         int charStart,
                         int charEnd,
                         int tokenCount,
                         String contentHash) {
        this.notebookId = notebookId;
        this.documentId = documentId;
        this.chunkIndex = chunkIndex;
        this.text = text;
        this.pageStart = pageStart;
        this.pageEnd = pageEnd;
        this.charStart = charStart;
        this.charEnd = charEnd;
        this.tokenCount = tokenCount;
        this.contentHash = contentHash;
    }

    public String getId() {
        return id;
    }

    public String getNotebookId() {
        return notebookId;
    }

    public String getDocumentId() {
        return documentId;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public String getText() {
        return text;
    }

    public Integer getPageStart() {
        return pageStart;
    }

    public Integer getPageEnd() {
        return pageEnd;
    }

    public int getCharStart() {
        return charStart;
    }

    public int getCharEnd() {
        return charEnd;
    }

    public int getTokenCount() {
        return tokenCount;
    }

    public String getContentHash() {
        return contentHash;
    }

    public String getEmbeddingFingerprint() {
        return embeddingFingerprint;
    }

    /**
     * Renseigne l'empreinte du modele d'embeddings utilisee pour ce chunk.
     */
    public void attachEmbeddingFingerprint(String fingerprint) {
        this.embeddingFingerprint = fingerprint;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
