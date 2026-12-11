package com.notebookmind.graph;

import com.notebookmind.common.util.TextNormalizer;

import java.util.Locale;

/**
 * Type d'entite du graphe de connaissances.
 *
 * <p>Le modele doit choisir dans cette liste fermee. Toute valeur inconnue est ramenee a
 * {@link #OTHER} : une extraction creative ne doit pas polluer l'index avec des types arbitraires.</p>
 */
public enum GraphEntityType {
    CONCEPT,
    DEFINITION,
    PERSON,
    ORGANIZATION,
    PLACE,
    EVENT,
    PROCESS,
    TOOL,
    OTHER;

    public static GraphEntityType parse(String value) {
        if (value == null || value.isBlank()) {
            return OTHER;
        }
        String normalized = TextNormalizer.normalizeForMatching(value)
                .replace(' ', '_')
                .toUpperCase(Locale.ROOT);
        try {
            return valueOf(normalized);
        } catch (IllegalArgumentException exception) {
            return OTHER;
        }
    }
}
