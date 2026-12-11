package com.notebookmind.graph;

import com.notebookmind.common.util.TextNormalizer;
import org.bson.types.ObjectId;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Entite du graphe de connaissances d'un notebook.
 *
 * <p>La cle metier est {@code notebookId + normalizedName + type} : deux mentions du meme concept
 * fusionnent, tandis qu'un meme nom peut designer un concept et une personne. Les alias servent a
 * rattacher les variantes de surface au noeud canonique.</p>
 */
@Document(collection = "graph_nodes")
@CompoundIndex(name = "notebook_normalized_type_unique",
        def = "{'notebookId': 1, 'normalizedName': 1, 'type': 1}",
        unique = true)
@CompoundIndex(name = "notebook_name", def = "{'notebookId': 1, 'normalizedName': 1}")
public class GraphNode {

    @Id
    private String id;

    @Indexed
    private String notebookId;

    private String name;

    private String normalizedName;

    private GraphEntityType type;

    private String description;

    private Set<String> aliases = new LinkedHashSet<>();

    private Set<String> chunkIds = new LinkedHashSet<>();

    private Set<String> documentIds = new LinkedHashSet<>();

    @CreatedDate
    private Instant createdAt;

    @LastModifiedDate
    private Instant updatedAt;

    /** Constructeur requis par Spring Data MongoDB. */
    protected GraphNode() {
    }

    public GraphNode(String notebookId, String name, GraphEntityType type) {
        this.id = new ObjectId().toHexString();
        this.notebookId = Objects.requireNonNull(notebookId, "notebookId");
        this.name = requireName(name);
        this.normalizedName = TextNormalizer.normalizeForMatching(this.name);
        this.type = type == null ? GraphEntityType.OTHER : type;
    }

    public void merge(String otherName,
                      String otherDescription,
                      List<String> otherAliases,
                      String chunkId,
                      String documentId) {
        if (otherDescription != null && (description == null
                || otherDescription.strip().length() > description.length())) {
            this.description = otherDescription.strip();
        }
        if (otherName != null) {
            String normalized = TextNormalizer.normalizeForMatching(otherName);
            if (!normalized.isEmpty() && !normalized.equals(normalizedName)) {
                aliases.add(otherName.strip());
            }
        }
        if (otherAliases != null) {
            for (String alias : otherAliases) {
                if (alias == null || alias.isBlank()) {
                    continue;
                }
                String normalized = TextNormalizer.normalizeForMatching(alias);
                if (!normalized.isEmpty() && !normalized.equals(normalizedName)) {
                    aliases.add(alias.strip());
                }
            }
        }
        addEvidence(chunkId, documentId);
    }

    public void addEvidence(String chunkId, String documentId) {
        if (chunkId != null) {
            chunkIds.add(chunkId);
        }
        if (documentId != null) {
            documentIds.add(documentId);
        }
    }

    private static String requireName(String name) {
        String normalized = name == null ? "" : name.strip();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("Un noeud de graphe doit avoir un nom.");
        }
        return normalized.length() <= 160 ? normalized : normalized.substring(0, 160);
    }

    public String getId() {
        return id;
    }

    public String getNotebookId() {
        return notebookId;
    }

    public String getName() {
        return name;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public GraphEntityType getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public List<String> getAliases() {
        return aliases == null ? List.of() : List.copyOf(aliases);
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
