package com.notebookmind.document.extract;

import com.notebookmind.document.TestDocuments;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfDocumentExtractorTest {

    private final PdfDocumentExtractor extractor = new PdfDocumentExtractor();

    @Test
    void shouldExtractEachPageSeparately() {
        byte[] pdf = TestDocuments.pdf(
                "Page one introduces the TCP protocol and its guarantees.",
                "Page two compares TCP and UDP for real time applications.");

        ExtractedDocument extracted = extractor.extract(pdf, SupportedDocumentTypes.PDF);

        assertThat(extracted.pageCount()).isEqualTo(2);
        assertThat(extracted.pages()).hasSize(2);
        assertThat(extracted.pages().get(0).pageNumber()).isEqualTo(1);
        assertThat(extracted.pages().get(0).text()).contains("Page one");
        assertThat(extracted.pages().get(1).pageNumber()).isEqualTo(2);
        assertThat(extracted.pages().get(1).text()).contains("Page two");
    }

    @Test
    void shouldRejectCorruptedPdf() {
        assertThatThrownBy(() -> extractor.extract("%PDF-1.7 not a real pdf".getBytes(),
                SupportedDocumentTypes.PDF))
                .isInstanceOf(DocumentExtractionException.class);
    }
}
