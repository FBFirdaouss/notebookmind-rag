package com.notebookmind.rag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Fusion Reciprocal Rank Fusion (RRF) de deux listes de passages.
 *
 * <p>Chaque liste est classee : un passage recoit {@code poids / (k + rang)}. Le score final est la
 * somme des contributions ; un chunk present dans les deux listes remonte donc naturellement.
 * L'ordre d'entree est conserve pour departager les egalites via l'identifiant de chunk, ce qui
 * rend la fusion deterministe et testable.</p>
 *
 * <p>Le classement vectoriel a un poids de 1,0 ; le classement graphe est pondere par
 * {@code graphWeight} (0,8 par defaut) pour ne pas ecraser la similarite semantique.</p>
 */
public final class RrfFusion {

    private RrfFusion() {
    }

    /**
     * Fusionne les deux classements sans appliquer de budget de contexte.
     *
     * @param vectorPassages passages vectoriels, du plus proche au moins proche
     * @param graphPassages  passages issus du graphe, du plus pertinent au moins pertinent
     * @param k              constante RRF (60 par defaut), bornee a 1 minimum
     * @param graphWeight    poids du graphe, borne entre 0 et 1
     */
    public static List<FusedPassage> fuse(List<RetrievedPassage> vectorPassages,
                                          List<RetrievedPassage> graphPassages,
                                          int k,
                                          double graphWeight) {
        int constant = Math.max(1, k);
        double weight = Math.max(0.0, Math.min(1.0, graphWeight));

        Map<String, Accumulator> byChunk = new LinkedHashMap<>();
        List<RetrievedPassage> vector = vectorPassages == null ? List.of() : vectorPassages;
        List<RetrievedPassage> graph = graphPassages == null ? List.of() : graphPassages;

        for (int index = 0; index < vector.size(); index++) {
            RetrievedPassage passage = vector.get(index);
            if (passage == null) {
                continue;
            }
            Accumulator accumulator = byChunk.computeIfAbsent(key(passage), ignored -> new Accumulator(passage));
            accumulator.addVector(1.0 / (constant + index + 1));
        }
        for (int index = 0; index < graph.size(); index++) {
            RetrievedPassage passage = graph.get(index);
            if (passage == null) {
                continue;
            }
            Accumulator accumulator = byChunk.computeIfAbsent(key(passage), ignored -> new Accumulator(passage));
            accumulator.addGraph(weight / (constant + index + 1));
        }

        List<FusedPassage> fused = new ArrayList<>(byChunk.size());
        for (Accumulator accumulator : byChunk.values()) {
            RetrievedPassage source = accumulator.passage;
            fused.add(new FusedPassage(
                    new RetrievedPassage(
                            source.chunkId(),
                            source.documentId(),
                            source.filename(),
                            source.pageStart(),
                            source.pageEnd(),
                            source.text(),
                            accumulator.score),
                    accumulator.score));
        }
        fused.sort(Comparator.comparingDouble(FusedPassage::score).reversed()
                .thenComparing(fusedPassage -> fusedPassage.passage().chunkId(),
                        Comparator.nullsLast(Comparator.naturalOrder())));
        return fused;
    }

    private static String key(RetrievedPassage passage) {
        String chunkId = passage.chunkId();
        if (chunkId != null && !chunkId.isBlank()) {
            return chunkId;
        }
        // Un chunk sans identifiant ne devrait pas exister ; on evite neanmoins de fusionner
        // arbitrairement deux passages differents.
        String text = passage.text() == null ? "" : passage.text();
        return (passage.documentId() == null ? "document" : passage.documentId())
                + "|" + text.hashCode();
    }

    /**
     * Passage fusionne : le score expose est le score RRF, pas la similarite d'origine.
     */
    public record FusedPassage(RetrievedPassage passage, double score) {
    }

    private static final class Accumulator {

        private final RetrievedPassage passage;
        private double score;
        private boolean vectorContributed;
        private boolean graphContributed;

        private Accumulator(RetrievedPassage passage) {
            this.passage = passage;
        }

        private void addVector(double contribution) {
            if (!vectorContributed) {
                score += contribution;
                vectorContributed = true;
            }
        }

        private void addGraph(double contribution) {
            if (!graphContributed) {
                score += contribution;
                graphContributed = true;
            }
        }
    }
}
