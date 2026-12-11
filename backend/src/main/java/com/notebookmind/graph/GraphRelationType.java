package com.notebookmind.graph;

import com.notebookmind.common.util.TextNormalizer;

import java.util.Locale;

/**
 * Normalisation du libelle d'une relation extraite.
 *
 * <p>Le libelle est mis en majuscules, sans accents, avec des underscores. Les libelles vides
 * sont remplaces par {@code RELIE_A} afin de ne jamais stocker une relation sans type.</p>
 */
public final class GraphRelationType {

    private static final int MAX_LENGTH = 80;

    private GraphRelationType() {
    }

    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String normalized = TextNormalizer.normalizeForMatching(value)
                .replace(' ', '_')
                .replace('-', '_')
                .replaceAll("_+", "_")
                .replaceAll("^_|_$", "")
                .toUpperCase(Locale.ROOT);
        return normalized.length() <= MAX_LENGTH
                ? normalized
                : normalized.substring(0, MAX_LENGTH);
    }
}
