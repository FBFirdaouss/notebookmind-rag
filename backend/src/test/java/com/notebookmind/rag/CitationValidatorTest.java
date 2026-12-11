package com.notebookmind.rag;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verification des citations : seuls les marqueurs correspondant a une source fournie survivent,
 * et une reponse sans aucune source valide n'est jamais consideree comme fondee.
 */
class CitationValidatorTest {

    private final CitationValidator validator = new CitationValidator();

    @Test
    void shouldKeepValidMarkersAndSortCitedSources() {
        CitationValidator.CitationValidation result =
                validator.validate("Le TCP est fiable [S2]. UDP ne l'est pas [S1].", 3);

        assertThat(result.grounded()).isTrue();
        assertThat(result.answer()).isEqualTo("Le TCP est fiable [S2]. UDP ne l'est pas [S1].");
        assertThat(result.citedSources()).containsExactly(1, 2);
    }

    @Test
    void shouldRemoveInventedMarkers() {
        CitationValidator.CitationValidation result =
                validator.validate("Fait reel [S1]. Invention [S9]. Zero [S0].", 2);

        assertThat(result.grounded()).isTrue();
        assertThat(result.answer()).isEqualTo("Fait reel [S1]. Invention. Zero.");
        assertThat(result.citedSources()).containsExactly(1);
    }

    @Test
    void shouldRejectAnswerWhenEveryMarkerIsInvented() {
        CitationValidator.CitationValidation result =
                validator.validate("Une affirmation [S7] et une autre [S12].", 2);

        assertThat(result.grounded()).isFalse();
        assertThat(result.answer()).isEqualTo("Une affirmation et une autre.");
        assertThat(result.citedSources()).isEmpty();
    }

    @Test
    void shouldNormalizeCombinedMarkers() {
        CitationValidator.CitationValidation result =
                validator.validate("Deux sources [S1, S3] appuient ce point.", 3);

        assertThat(result.grounded()).isTrue();
        assertThat(result.answer()).isEqualTo("Deux sources [S1][S3] appuient ce point.");
        assertThat(result.citedSources()).containsExactly(1, 3);
    }

    @Test
    void shouldRejectAnswerWithoutAnyMarker() {
        CitationValidator.CitationValidation result =
                validator.validate("Cette reponse ne cite rien du tout.", 3);

        assertThat(result.grounded()).isFalse();
        assertThat(result.answer()).isEqualTo("Cette reponse ne cite rien du tout.");
        assertThat(result.citedSources()).isEmpty();
    }

    @Test
    void shouldRejectBlankAnswer() {
        CitationValidator.CitationValidation result = validator.validate("   ", 3);

        assertThat(result.grounded()).isFalse();
        assertThat(result.answer()).isEmpty();
        assertThat(result.citedSources()).isEmpty();
    }

    @Test
    void shouldRejectMarkerWhenNoSourceExists() {
        CitationValidator.CitationValidation result = validator.validate("Reponse [S1].", 0);

        assertThat(result.grounded()).isFalse();
        assertThat(result.answer()).isEqualTo("Reponse.");
        assertThat(result.citedSources()).isEmpty();
    }
}
