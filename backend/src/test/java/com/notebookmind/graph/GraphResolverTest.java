package com.notebookmind.graph;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verification de la resolution du graphe : fusion des mentions, alias, types distincts,
 * creation implicite d'entites et deduplication des relations.
 */
class GraphResolverTest {

    private static final String NOTEBOOK = "notebook-1";

    @Test
    void shouldMergeMentionsOfTheSameEntityAndKeepEvidence() {
        List<GraphEntityObservation> entities = List.of(
                new GraphEntityObservation("TCP", GraphEntityType.CONCEPT,
                        "Protocole fiable.", List.of(), "chunk-1", "doc-1"),
                new GraphEntityObservation("tcp", GraphEntityType.CONCEPT,
                        "Protocole de transport fiable et oriente connexion.",
                        List.of("Transmission Control Protocol"), "chunk-2", "doc-2"));

        GraphResolver.Result result = GraphResolver.resolve(NOTEBOOK, entities, List.of());

        assertThat(result.nodes()).hasSize(1);
        GraphNode node = result.nodes().get(0);
        assertThat(node.getName()).isEqualTo("TCP");
        assertThat(node.getNormalizedName()).isEqualTo("tcp");
        assertThat(node.getDescription()).contains("oriente connexion");
        assertThat(node.getAliases()).contains("Transmission Control Protocol");
        assertThat(node.getChunkIds()).containsExactlyInAnyOrder("chunk-1", "chunk-2");
        assertThat(node.getDocumentIds()).containsExactlyInAnyOrder("doc-1", "doc-2");
        assertThat(result.edges()).isEmpty();
    }

    @Test
    void shouldKeepSameNameWithDifferentTypes() {
        List<GraphEntityObservation> entities = List.of(
                new GraphEntityObservation("Paris", GraphEntityType.PLACE,
                        "Capitale de la France.", List.of(), "chunk-1", "doc-1"),
                new GraphEntityObservation("Paris", GraphEntityType.PERSON,
                        "Personnage de la mythologie.", List.of(), "chunk-2", "doc-1"));

        GraphResolver.Result result = GraphResolver.resolve(NOTEBOOK, entities, List.of());

        assertThat(result.nodes()).hasSize(2);
        assertThat(result.nodes())
                .extracting(GraphNode::getType)
                .containsExactlyInAnyOrder(GraphEntityType.PLACE, GraphEntityType.PERSON);
    }

    @Test
    void shouldCreateImplicitEntityForRelationEndpoint() {
        List<GraphEntityObservation> entities = List.of(
                new GraphEntityObservation("TCP", GraphEntityType.CONCEPT,
                        null, List.of(), "chunk-1", "doc-1"));
        List<GraphRelationObservation> relations = List.of(
                new GraphRelationObservation("TCP", "UDP", "COMPARE_A",
                        "TCP est fiable, UDP non.", "chunk-1", "doc-1"));

        GraphResolver.Result result = GraphResolver.resolve(NOTEBOOK, entities, relations);

        assertThat(result.nodes()).hasSize(2);
        GraphNode udp = result.nodes().stream()
                .filter(node -> node.getName().equals("UDP"))
                .findFirst()
                .orElseThrow();
        assertThat(udp.getType()).isEqualTo(GraphEntityType.OTHER);
        assertThat(udp.getChunkIds()).containsExactly("chunk-1");
        assertThat(result.edges()).hasSize(1);
        assertThat(result.edges().get(0).getType()).isEqualTo("COMPARE_A");
    }

    @Test
    void shouldDeduplicateRelationsAndIncrementWeight() {
        List<GraphEntityObservation> entities = List.of(
                new GraphEntityObservation("TCP", GraphEntityType.CONCEPT,
                        null, List.of(), "chunk-1", "doc-1"),
                new GraphEntityObservation("Ordre", GraphEntityType.CONCEPT,
                        null, List.of(), "chunk-1", "doc-1"));
        List<GraphRelationObservation> relations = List.of(
                new GraphRelationObservation("TCP", "Ordre", "GARANTIT",
                        "Premiere mention.", "chunk-1", "doc-1"),
                new GraphRelationObservation("tcp", "ordre", "garantit",
                        "Seconde mention plus detaillee.", "chunk-2", "doc-2"));

        GraphResolver.Result result = GraphResolver.resolve(NOTEBOOK, entities, relations);

        assertThat(result.edges()).hasSize(1);
        GraphEdge edge = result.edges().get(0);
        assertThat(edge.getType()).isEqualTo("GARANTIT");
        assertThat(edge.getWeight()).isEqualTo(2);
        assertThat(edge.getChunkIds()).containsExactlyInAnyOrder("chunk-1", "chunk-2");
        assertThat(edge.getDescription()).isEqualTo("Seconde mention plus detaillee.");
    }

    @Test
    void shouldIgnoreSelfLoopsAndBlankRelations() {
        List<GraphEntityObservation> entities = List.of(
                new GraphEntityObservation("TCP", GraphEntityType.CONCEPT,
                        null, List.of(), "chunk-1", "doc-1"));
        List<GraphRelationObservation> relations = List.of(
                new GraphRelationObservation("TCP", "TCP", "EGAL_A",
                        null, "chunk-1", "doc-1"),
                new GraphRelationObservation("TCP", " ", "RELIE_A",
                        null, "chunk-1", "doc-1"),
                new GraphRelationObservation("TCP", "UDP", " ",
                        null, "chunk-1", "doc-1"));

        GraphResolver.Result result = GraphResolver.resolve(NOTEBOOK, entities, relations);

        assertThat(result.edges()).isEmpty();
        assertThat(result.nodes()).hasSize(1);
    }
}
