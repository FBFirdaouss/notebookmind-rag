package com.notebookmind.graph;

import com.notebookmind.common.util.TextNormalizer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Resolution des mentions brutes en noeuds canoniques et aretes fusionnees.
 *
 * <p>La resolution est volontairement deterministe : ordre d'insertion preserve, alias rattaches
 * au premier noeud connu, relations dedupliquees par {@code source + cible + type}. Une entite
 * citee uniquement comme extremite de relation est creee en type {@code OTHER} pour ne jamais
 * perdre une arete.</p>
 */
public final class GraphResolver {

    private GraphResolver() {
    }

    public record Result(List<GraphNode> nodes, List<GraphEdge> edges) {
    }

    public static Result resolve(String notebookId,
                                 List<GraphEntityObservation> entities,
                                 List<GraphRelationObservation> relations) {
        Map<String, GraphNode> nodesByKey = new LinkedHashMap<>();
        Map<String, Map<GraphEntityType, String>> typedNames = new HashMap<>();
        Map<String, String> nameToKey = new HashMap<>();
        Map<String, String> aliasToKey = new HashMap<>();

        for (GraphEntityObservation entity : entities) {
            addEntity(notebookId, entity, nodesByKey, typedNames, nameToKey, aliasToKey);
        }

        Map<String, GraphEdge> edgesByKey = new LinkedHashMap<>();
        for (GraphRelationObservation relation : relations) {
            String type = GraphRelationType.normalize(relation.type());
            if (type.isEmpty()) {
                continue;
            }
            String sourceKey = resolveRelationEndpoint(
                    notebookId, relation.sourceName(), relation, nodesByKey,
                    typedNames, nameToKey, aliasToKey);
            String targetKey = resolveRelationEndpoint(
                    notebookId, relation.targetName(), relation, nodesByKey,
                    typedNames, nameToKey, aliasToKey);
            if (sourceKey == null || targetKey == null || sourceKey.equals(targetKey)) {
                continue;
            }
            String edgeKey = sourceKey + "->" + targetKey + "|" + type;
            GraphEdge edge = edgesByKey.get(edgeKey);
            if (edge == null) {
                edge = new GraphEdge(
                        notebookId,
                        nodesByKey.get(sourceKey).getId(),
                        nodesByKey.get(targetKey).getId(),
                        type);
                edgesByKey.put(edgeKey, edge);
            }
            edge.merge(relation.description(), relation.chunkId(), relation.documentId());
        }

        return new Result(
                new ArrayList<>(nodesByKey.values()),
                new ArrayList<>(edgesByKey.values()));
    }

    private static String addEntity(String notebookId,
                                    GraphEntityObservation entity,
                                    Map<String, GraphNode> nodesByKey,
                                    Map<String, Map<GraphEntityType, String>> typedNames,
                                    Map<String, String> nameToKey,
                                    Map<String, String> aliasToKey) {
        String normalized = TextNormalizer.normalizeForMatching(entity.name());
        if (normalized.isEmpty()) {
            return null;
        }
        GraphEntityType type = entity.type() == null ? GraphEntityType.OTHER : entity.type();

        String key = aliasToKey.get(normalized);
        if (key == null) {
            key = typedNames
                    .getOrDefault(normalized, Map.of())
                    .get(type);
        }
        if (key == null) {
            key = normalized + "|" + type.name();
            nodesByKey.put(key, new GraphNode(notebookId, entity.name(), type));
            typedNames.computeIfAbsent(normalized, ignored -> new HashMap<>()).put(type, key);
            nameToKey.putIfAbsent(normalized, key);
        }

        GraphNode node = nodesByKey.get(key);
        node.merge(entity.name(), entity.description(), entity.aliases(),
                entity.chunkId(), entity.documentId());
        registerAliases(entity.aliases(), normalized, key, aliasToKey);
        return key;
    }

    private static String resolveRelationEndpoint(String notebookId,
                                                  String rawName,
                                                  GraphRelationObservation relation,
                                                  Map<String, GraphNode> nodesByKey,
                                                  Map<String, Map<GraphEntityType, String>> typedNames,
                                                  Map<String, String> nameToKey,
                                                  Map<String, String> aliasToKey) {
        String normalized = TextNormalizer.normalizeForMatching(rawName);
        if (normalized.isEmpty()) {
            return null;
        }
        String key = aliasToKey.get(normalized);
        if (key == null) {
            key = nameToKey.get(normalized);
        }
        if (key != null) {
            nodesByKey.get(key).addEvidence(relation.chunkId(), relation.documentId());
            return key;
        }

        GraphEntityObservation implicit = new GraphEntityObservation(
                rawName,
                GraphEntityType.OTHER,
                null,
                List.of(),
                relation.chunkId(),
                relation.documentId());
        return addEntity(notebookId, implicit, nodesByKey, typedNames, nameToKey, aliasToKey);
    }

    private static void registerAliases(List<String> aliases,
                                        String canonicalNormalized,
                                        String key,
                                        Map<String, String> aliasToKey) {
        if (aliases == null) {
            return;
        }
        for (String alias : aliases) {
            String normalized = TextNormalizer.normalizeForMatching(alias);
            if (normalized.isEmpty() || normalized.equals(canonicalNormalized)) {
                continue;
            }
            aliasToKey.putIfAbsent(normalized, key);
        }
    }

    /**
     * Cle d'affichage stable pour les tests et les logs.
     */
    static String displayKey(String name, GraphEntityType type) {
        return TextNormalizer.normalizeForMatching(name)
                + "|"
                + (type == null ? GraphEntityType.OTHER : type).name().toUpperCase(Locale.ROOT);
    }
}
