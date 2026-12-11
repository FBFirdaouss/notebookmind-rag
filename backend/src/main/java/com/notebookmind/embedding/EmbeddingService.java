package com.notebookmind.embedding;

import com.notebookmind.common.config.AppProperties;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Calcul des embeddings par lots.
 *
 * <p>Le modele Gemini est cree uniquement si {@code GEMINI_API_KEY} est definie. Sans cle, le
 * service reste instanciable (le contexte demarre) mais echoue avec un message explicite des
 * qu'une ingestion demande des vecteurs.</p>
 */
@Service
public class EmbeddingService {

    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;
    private final int dimensions;
    private final int batchSize;

    public EmbeddingService(ObjectProvider<EmbeddingModel> embeddingModelProvider,
                            AppProperties properties) {
        this.embeddingModelProvider = embeddingModelProvider;
        this.dimensions = properties.ai().embedding().dimensions();
        this.batchSize = properties.ai().embedding().batchSize();
    }

    /**
     * Vectorise les textes dans l'ordre fourni. Chaque vecteur a exactement
     * {@code app.ai.embedding.dimensions} composantes.
     */
    public List<float[]> embedAll(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        EmbeddingModel model = requireModel();

        List<float[]> vectors = new ArrayList<>(texts.size());
        for (int start = 0; start < texts.size(); start += batchSize) {
            int end = Math.min(start + batchSize, texts.size());
            List<TextSegment> segments = texts.subList(start, end).stream()
                    .map(TextSegment::from)
                    .toList();
            Response<List<Embedding>> response;
            try {
                response = model.embedAll(segments);
            } catch (RuntimeException exception) {
                throw new EmbeddingException(
                        "Le fournisseur d'embeddings a echoue. Verifiez la cle Gemini et le quota.",
                        exception);
            }
            List<Embedding> embeddings = response == null ? null : response.content();
            if (embeddings == null || embeddings.size() != segments.size()) {
                throw new EmbeddingException(
                        "Reponse d'embeddings invalide : nombre de vecteurs inattendu.");
            }
            for (Embedding embedding : embeddings) {
                float[] vector = embedding == null ? null : embedding.vector();
                if (vector == null || vector.length != dimensions) {
                    throw new EmbeddingException(
                            "Dimension d'embedding inattendue : attendu " + dimensions + ".");
                }
                vectors.add(vector);
            }
        }
        return vectors;
    }

    private EmbeddingModel requireModel() {
        EmbeddingModel model = embeddingModelProvider.getIfAvailable();
        if (model == null) {
            throw new EmbeddingException(
                    "GEMINI_API_KEY n'est pas definie : impossible de calculer les embeddings.");
        }
        return model;
    }
}
