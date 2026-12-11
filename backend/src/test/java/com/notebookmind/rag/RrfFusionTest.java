package com.notebookmind.rag;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

/**
 * Verification de la fusion RRF : deduplication par chunk, poids du graphe, determinisme et
 * bornage de la configuration.
 */
class RrfFusionTest {

    private static final int K = 60;
    private static final double GRAPH_WEIGHT = 0.8;

    @Test
    void shouldFuseAndDeduplicatePassagesPresentInBothLists() {
        List<RetrievedPassage> vector = List.of(
                passage("c1", "reseau.pdf", "vectoriel 1"),
                passage("c2", "reseau.pdf", "vectoriel 2"));
        List<RetrievedPassage> graph = List.of(
                passage("c3", "graphe.pdf", "graphe 1"),
                passage("c1", "autre-nom.pdf", "graphe 2"));

        List<RrfFusion.FusedPassage> fused = RrfFusion.fuse(vector, graph, K, GRAPH_WEIGHT);

        assertThat(fused).extracting(result -> result.passage().chunkId())
                .containsExactly("c1", "c2", "c3");
        RrfFusion.FusedPassage first = fused.get(0);
        assertThat(first.score())
                .isCloseTo(1.0 / 61 + 0.8 / 62, offset(1e-9));
        assertThat(first.passage().filename()).isEqualTo("reseau.pdf");
        assertThat(fused.get(1).score()).isCloseTo(1.0 / 62, offset(1e-9));
        assertThat(fused.get(2).score()).isCloseTo(0.8 / 61, offset(1e-9));
    }

    @Test
    void shouldBoostChunkPresentInBothRankings() {
        RetrievedPassage shared = passage("shared", "cours.pdf", "texte");
        RetrievedPassage onlyVector = passage("vector", "cours.pdf", "texte");

        List<RrfFusion.FusedPassage> fused = RrfFusion.fuse(
                List.of(shared, onlyVector),
                List.of(shared),
                K,
                GRAPH_WEIGHT);

        assertThat(fused.get(0).passage().chunkId()).isEqualTo("shared");
        assertThat(fused.get(0).score())
                .isCloseTo(1.0 / 61 + 0.8 / 61, offset(1e-9));
        assertThat(fused.get(1).score()).isCloseTo(1.0 / 62, offset(1e-9));
    }

    @Test
    void shouldOrderTiesByChunkId() {
        List<RrfFusion.FusedPassage> fused = RrfFusion.fuse(
                List.of(passage("b", "cours.pdf", "b")),
                List.of(passage("a", "cours.pdf", "a")),
                1,
                1.0);

        assertThat(fused).extracting(result -> result.passage().chunkId())
                .containsExactly("a", "b");
        assertThat(fused.get(0).score()).isCloseTo(0.5, offset(1e-9));
    }

    @Test
    void shouldHandleEmptyListsAndClampConfiguration() {
        assertThat(RrfFusion.fuse(List.of(), List.of(), K, GRAPH_WEIGHT)).isEmpty();
        assertThat(RrfFusion.fuse(null, null, K, GRAPH_WEIGHT)).isEmpty();

        List<RrfFusion.FusedPassage> fused = RrfFusion.fuse(
                List.of(passage("c", "cours.pdf", "c")),
                List.of(passage("c", "cours.pdf", "c")),
                0,
                2.0);

        assertThat(fused).hasSize(1);
        assertThat(fused.get(0).score()).isCloseTo(1.0, offset(1e-9));
    }

    private static RetrievedPassage passage(String chunkId, String filename, String text) {
        return new RetrievedPassage(chunkId, "doc-1", filename, 1, 1, text, 0.9);
    }
}
