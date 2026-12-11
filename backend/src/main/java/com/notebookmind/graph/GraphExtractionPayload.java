package com.notebookmind.graph;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Objects;

/**
 * Charge utile JSON demandee au modele pour un lot de chunks.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GraphExtractionPayload(
        List<Entity> entities,
        List<Relation> relations
) {

    public GraphExtractionPayload {
        entities = entities == null
                ? List.of()
                : entities.stream().filter(Objects::nonNull).toList();
        relations = relations == null
                ? List.of()
                : relations.stream().filter(Objects::nonNull).toList();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Entity(
            String name,
            String type,
            String description,
            List<String> aliases,
            Integer chunk
    ) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Relation(
            String source,
            String target,
            String type,
            String description,
            Integer chunk
    ) {
    }
}
