package com.notebookmind.common.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TextNormalizerTest {

    @Test
    void shouldRemoveAccentsAndNormalizeCase() {
        assertThat(TextNormalizer.normalizeForMatching("Protocole Réseau"))
                .isEqualTo("protocole reseau");
    }

    @Test
    void shouldExpandFrenchLigatures() {
        assertThat(TextNormalizer.normalizeForMatching("Œuvre et Æther"))
                .isEqualTo("oeuvre et aether");
    }

    @Test
    void shouldNeutralizePunctuationAndExtraSpaces() {
        assertThat(TextNormalizer.normalizeForMatching("TCP/IP, UDP ; QUIC!"))
                .isEqualTo("tcp ip udp quic");
    }

    @Test
    void shouldReturnEmptyStringForNull() {
        assertThat(TextNormalizer.normalizeForMatching(null)).isEmpty();
    }

    @Test
    void shouldPreserveParagraphsWhenCleaningExtractedText() {
        String raw = "Titre\r\n\r\n\r\n\r\nPremier   paragraphe\u0000\r\n";

        String cleaned = TextNormalizer.cleanExtractedText(raw);

        assertThat(cleaned).isEqualTo("Titre\n\nPremier   paragraphe");
    }

    @Test
    void shouldCompactTextForSnippets() {
        assertThat(TextNormalizer.toSingleLine("  un   extrait\nsur deux lignes  "))
                .isEqualTo("un extrait sur deux lignes");
    }
}
