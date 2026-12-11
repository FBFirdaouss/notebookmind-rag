package com.notebookmind.common.util;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normalisation du texte francais.
 *
 * <p>Deux usages distincts :</p>
 * <ul>
 *   <li>{@link #normalizeForMatching(String)} produit une cle de comparaison stable pour les
 *       entites du graphe et la recherche lexicale (accents et ligatures supprimes) ;</li>
 *   <li>{@link #cleanExtractedText(String)} nettoie le texte issu de PDF/DOCX sans ecraser
 *       les paragraphes, afin de conserver des passages lisibles et des offsets coherents.</li>
 * </ul>
 */
public final class TextNormalizer {

    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cntrl}&&[^\\n\\t]]");
    private static final Pattern TRAILING_SPACES = Pattern.compile("[ \\t]+\\n");
    private static final Pattern MULTIPLE_BLANK_LINES = Pattern.compile("\\n{3,}");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern NON_MATCHING_CHARS = Pattern.compile("[^a-z0-9'\\s-]");

    private TextNormalizer() {
    }

    /**
     * Cle canonique : minuscules, sans accents, ligatures developpees, ponctuation neutralisee.
     * Exemple : "Protocole TCP/IP" -> "protocole tcp ip".
     */
    public static String normalizeForMatching(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace("œ", "oe")
                .replace("Œ", "OE")
                .replace("æ", "ae")
                .replace("Æ", "AE")
                .toLowerCase(Locale.ROOT)
                .replace('’', '\'');

        return NON_MATCHING_CHARS.matcher(decomposed)
                .replaceAll(" ")
                .trim()
                .replaceAll("\\s+", " ");
    }

    /**
     * Nettoyage conservateur du texte extrait : fins de ligne uniformes, caracteres de controle
     * supprimes, espaces de fin de ligne retires, sauts de ligne excessifs compresses.
     */
    public static String cleanExtractedText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace('\u00A0', ' ')
                .replace('\u202F', ' ')
                .replace('\uFEFF', ' ');
        text = CONTROL_CHARS.matcher(text).replaceAll(" ");
        text = TRAILING_SPACES.matcher(text).replaceAll("\n");
        text = MULTIPLE_BLANK_LINES.matcher(text).replaceAll("\n\n");
        return text.strip();
    }

    /**
     * Compacte un extrait pour l'affichage (une seule ligne, longueur bornee).
     */
    public static String toSingleLine(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        return WHITESPACE.matcher(input).replaceAll(" ").trim();
    }
}
