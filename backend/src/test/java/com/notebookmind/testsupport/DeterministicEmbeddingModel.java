package com.notebookmind.testsupport;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;

import java.util.ArrayList;
import java.util.List;

/**
 * Modele d'embeddings deterministe pour les tests : aucun appel reseau, vecteurs reproductibles.
 *
 * <p>Chaque composante derive du hash du texte, ce qui suffit a verifier le pipeline
 * (batching, dimensions, indexation) sans dependre du quota Gemini.</p>
 */
public final class DeterministicEmbeddingModel implements EmbeddingModel {

    private final int dimensions;

    public DeterministicEmbeddingModel(int dimensions) {
        this.dimensions = dimensions;
    }

    @Override
    public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
        List<Embedding> embeddings = new ArrayList<>(segments.size());
        for (TextSegment segment : segments) {
            embeddings.add(Embedding.from(vectorFor(segment.text())));
        }
        return Response.from(embeddings);
    }

    private float[] vectorFor(String text) {
        float[] vector = new float[dimensions];
        int seed = text == null ? 0 : text.hashCode();
        for (int index = 0; index < dimensions; index++) {
            seed = 31 * seed + index;
            vector[index] = ((seed % 2000) - 1000) / 1000.0f;
        }
        vector[0] = Math.abs(vector[0]) < 0.001f ? 0.001f : vector[0];
        return vector;
    }
}
