package com.notebookmind.document.chunk;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.document.extract.ExtractedDocument;
import com.notebookmind.document.extract.ExtractedPage;
import com.notebookmind.document.extract.SupportedDocumentTypes;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentChunkerTest {

    private final DocumentChunker chunker = new DocumentChunker(properties(100, 20));

    @Test
    void shouldChunkWithOverlapAndRealPageRanges() {
        String pageOne = sentences("Premiere page", 8);
        String pageTwo = sentences("Seconde page", 8);

        List<DocumentChunkDraft> chunks = chunker.chunk(new ExtractedDocument(
                SupportedDocumentTypes.PDF,
                2,
                List.of(new ExtractedPage(1, pageOne), new ExtractedPage(2, pageTwo))));

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.text()).isNotBlank();
            assertThat(chunk.tokenCount()).isLessThanOrEqualTo(100);
            assertThat(chunk.charEnd()).isGreaterThan(chunk.charStart());
            assertThat(chunk.pageStart()).isNotNull();
            assertThat(chunk.pageEnd()).isNotNull();
            assertThat(chunk.pageStart()).isLessThanOrEqualTo(chunk.pageEnd());
        });
        assertThat(chunks.get(0).pageStart()).isEqualTo(1);
        assertThat(chunks.get(chunks.size() - 1).pageEnd()).isEqualTo(2);

        String firstChunkText = chunks.get(0).text();
        String[] sentences = firstChunkText.split("(?<=\\.) ");
        String lastSentence = sentences[sentences.length - 1];
        assertThat(chunks.get(1).text()).contains(lastSentence);
    }

    @Test
    void shouldNotInventPagesForDocx() {
        List<DocumentChunkDraft> chunks = chunker.chunk(new ExtractedDocument(
                SupportedDocumentTypes.DOCX,
                0,
                List.of(new ExtractedPage(null, sentences("Document Word", 5)))));

        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.pageStart()).isNull();
            assertThat(chunk.pageEnd()).isNull();
        });
    }

    @Test
    void shouldReturnNoChunkWhenTextIsBlank() {
        List<DocumentChunkDraft> chunks = chunker.chunk(new ExtractedDocument(
                SupportedDocumentTypes.PDF,
                2,
                List.of(new ExtractedPage(1, "   "), new ExtractedPage(2, ""))));

        assertThat(chunks).isEmpty();
    }

    @Test
    void shouldSplitVeryLongSentenceOnWordBoundaries() {
        String longSentence = IntStream.range(0, 500)
                .mapToObj(index -> "mot" + index)
                .reduce((left, right) -> left + " " + right)
                .orElseThrow();

        List<DocumentChunkDraft> chunks = chunker.chunk(new ExtractedDocument(
                SupportedDocumentTypes.PDF,
                1,
                List.of(new ExtractedPage(1, longSentence))));

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allSatisfy(chunk -> assertThat(chunk.tokenCount()).isLessThanOrEqualTo(100));
    }

    private static String sentences(String prefix, int count) {
        StringBuilder text = new StringBuilder();
        for (int index = 1; index <= count; index++) {
            if (!text.isEmpty()) {
                text.append(' ');
            }
            text.append(prefix).append(" phrase ").append(index)
                    .append(" decrit un concept important du cours.");
        }
        return text.toString();
    }

    private static AppProperties properties(int chunkSize, int overlap) {
        return new AppProperties(
                new AppProperties.Cors(List.of("http://localhost:5173")),
                new AppProperties.Ai(
                        "gemini",
                        "",
                        new AppProperties.Chat("gemini-2.5-flash", 0.2, 2048, Duration.ofSeconds(90)),
                        new AppProperties.Embedding("gemini-embedding-001", 768, "RETRIEVAL_DOCUMENT", 32)),
                new AppProperties.VectorStore(
                        "http://localhost:8000", Duration.ofSeconds(5),
                        "default_tenant", "default_database"),
                new AppProperties.Ingestion(15_728_640, 4, chunkSize, overlap, 2, 32),
                new AppProperties.Rag(20, 0.35, 12, 6000, 60, 0.8, 4),
                new AppProperties.Graph(true, 2, 40, 80, 12, 15, 4, 12000, true));
    }
}
