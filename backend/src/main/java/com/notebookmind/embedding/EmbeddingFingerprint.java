package com.notebookmind.embedding;

import com.notebookmind.common.config.AppProperties;

/**
 * Empreinte du modele d'embeddings utilise pour un notebook.
 *
 * <p>Deux notebooks ne peuvent pas melanger des vecteurs de modeles, de dimensions ou de tache
 * differents dans une meme collection Chroma : Chroma fixe la dimension a la creation de la
 * collection. L'empreinte est stockee sur les chunks et le notebook pour detecter ce cas.</p>
 */
public record EmbeddingFingerprint(String model, int dimensions, String taskType) {

    public static EmbeddingFingerprint from(AppProperties.Embedding embedding) {
        return new EmbeddingFingerprint(
                embedding.model(), embedding.dimensions(), embedding.taskType());
    }

    public String value() {
        return model + ":" + dimensions + ":" + taskType;
    }
}
