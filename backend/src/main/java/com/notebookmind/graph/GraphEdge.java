package com.notebookmind.graph;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Relation orientee entre deux entites d'un notebook.
 *
 * <p>La cle metier {@code notebookId + sourceId + targetId + type} fusionne les mentions
 * repetees : le poids compte les occurrences et les chunks d'evidence restent attaches. Le
 * graphe est parcouru comme non oriente pour le retrieval, mais l'orientation d'origine reste
 * affichee.</p>
 */
@Document(collection = "graph_edges")
@CompoundIndex(name = "notebook_edge_unique",
        def = "{'notebookId': 1, 'sourceId': 1, 'targetId': 1, 'type': 1}",
        unique = true)
@CompoundIndex(name = "notebook_source", def = "{'notebookId': 1, 'sourceId': 1}")
@CompoundIndex(name = "notebook_target", def = "{'notebookId': 1, 'targetId': 1}")
public class GraphEdge {

    @Id
    private String id;

    @Indexed
    private String notebookId;

    private String sourceId;

    private String targetId;

    private String type;

    private String description;

    private int weight;

    private Set<String> chunkIds = new LinkedHashSet<>();

    private Set<String> documentIds = new LinkedHashSet<>();

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** Constructeur requis par Spring Data MongoDB. */
    protected GraphEdge() {
    }

    public GraphEdge(String notebookId, String sourceId, String targetId, String type) {
        this.id = new ObjectId().toHexString();
        this.notebookId = Objects.requireNonNull(notebookId, "notebookId");
        this.sourceId = Objects.requireNonNull(sourceId, "sourceId");
        this.targetId = Objects.requireNonNull(targetId, "targetId");
        this.type = requireType(type);
        this.weight = 0;
    }

    public void merge(String otherDescription, String chunkId, String documentId) {
        if (otherDescription != null && (description == null
                || otherDescription.strip().length() > description.length())) {
            this.description = otherDescription.strip();
        }
        if (chunkId != null) {
            chunkIds.add(chunkId);
        }
        if (documentId != null) {
            documentIds.add(documentId);
        }
        weight++;
    }

    private static String requireType(String type) {
        String normalized = GraphRelationType.normalize(type);
        if (normalized.isEmpty()) {
            return "RELIE_A";
        }
        return normalized;
    }

    public String getId() {
        return id;
    }

    public String getNotebookId() {
        return notebookId;
    }

    public String getSourceId() {
        return sourceId;
    }

    public String getTargetId() {
        return targetId;
    }

    public String getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public int getWeight() {
        return weight;
    }

    public Set<String> getChunkIds() {
        return chunkIds == null ? Set.of() : Set.copyOf(chunkIds);
    }

    public Set<String> getDocumentIds() {
        return documentIds == null ? Set.of() : Set.copyOf(documentIds);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
