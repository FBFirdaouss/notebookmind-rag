package com.notebookmind.rag;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validation des marqueurs de citation produits par le modele.
 *
 * <p>Seuls les marqueurs {@code [S1]} ... {@code [Sn]} correspondant a une source reellement
 * fournie sont conserves. Les marqueurs inventes sont supprimes : aucune page ni aucun document
 * ne peut etre fabrique par le modele. Une reponse sans aucun marqueur valide n'est pas fondee.</p>
 */
public class CitationValidator {

    private static final Pattern COMBINED_MARKERS =
            Pattern.compile("\\[\\s*(S\\d+(?:\\s*[,;]\\s*S\\d+)+)\\s*]");
    private static final Pattern SINGLE_MARKER = Pattern.compile("\\[(S(\\d+))]");
    private static final Pattern MULTIPLE_SPACES = Pattern.compile("[ \\t]{2,}");

    /**
     * @param answer       texte nettoye, sans marqueur invente
     * @param citedSources numeros de sources valides effectivement cites, tries
     * @param grounded     vrai si au moins une source valide est citee
     */
    public record CitationValidation(String answer, List<Integer> citedSources, boolean grounded) {
    }

    public CitationValidation validate(String answer, int sourceCount) {
        if (answer == null || answer.isBlank()) {
            return new CitationValidation("", List.of(), false);
        }
        String normalized = normalizeCombinedMarkers(answer);
        Matcher matcher = SINGLE_MARKER.matcher(normalized);
        StringBuilder cleaned = new StringBuilder();
        Set<Integer> cited = new TreeSet<>();

        while (matcher.find()) {
            int index = Integer.parseInt(matcher.group(2));
            if (index >= 1 && index <= sourceCount) {
                cited.add(index);
                matcher.appendReplacement(cleaned, Matcher.quoteReplacement(matcher.group()));
            } else {
                matcher.appendReplacement(cleaned, "");
            }
        }
        matcher.appendTail(cleaned);

        String text = MULTIPLE_SPACES.matcher(cleaned.toString())
                .replaceAll(" ")
                .replaceAll("\\s+([.,;:!?])", "$1")
                .strip();
        return new CitationValidation(text, List.copyOf(cited), !cited.isEmpty());
    }

    /**
     * Transforme {@code [S1, S2]} en {@code [S1][S2]} avant validation, sans toucher aux
     * marqueurs simples.
     */
    private static String normalizeCombinedMarkers(String answer) {
        Matcher matcher = COMBINED_MARKERS.matcher(answer);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            List<String> markers = new ArrayList<>();
            for (String token : matcher.group(1).split("\\s*[,;]\\s*")) {
                markers.add("[" + token + "]");
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(String.join("", markers)));
        }
        matcher.appendTail(result);
        return result.toString();
    }
}
