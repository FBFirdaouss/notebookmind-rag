package com.notebookmind.document.extract;

import com.notebookmind.document.TestDocuments;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocxDocumentExtractorTest {

    private final DocxDocumentExtractor extractor = new DocxDocumentExtractor();

    @Test
    void shouldExtractParagraphsAndTables() {
        byte[] docx = TestDocuments.docx(
                "Le modele OSI comporte sept couches.",
                "La couche transport assure la fiabilite de bout en bout.");

        ExtractedDocument extracted = extractor.extract(docx, SupportedDocumentTypes.DOCX);

        assertThat(extracted.pageCount()).isZero();
        assertThat(extracted.pages()).hasSize(1);
        assertThat(extracted.pages().get(0).pageNumber()).isNull();
        assertThat(extracted.pages().get(0).text())
                .contains("Le modele OSI")
                .contains("La couche transport");
    }

    @Test
    void shouldRejectCorruptedDocx() {
        assertThatThrownBy(() -> extractor.extract(new byte[]{1, 2, 3}, SupportedDocumentTypes.DOCX))
                .isInstanceOf(DocumentExtractionException.class);
    }
}
