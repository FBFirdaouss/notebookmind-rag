package com.notebookmind.embedding;

import com.notebookmind.common.config.AppProperties;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmbeddingServiceTest {

    @Test
    void shouldEmbedInBatchesAndPreserveOrder() {
        AtomicInteger calls = new AtomicInteger();
        EmbeddingModel model = new EmbeddingModel() {
            @Override
            public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
                calls.incrementAndGet();
                return Response.from(segments.stream()
                        .map(segment -> Embedding.from(vector(segment.text())))
                        .toList());
            }
        };

        EmbeddingService service = new EmbeddingService(provider(model), properties(3, 2));
        List<float[]> vectors = service.embedAll(List.of("un", "deux", "trois", "quatre", "cinq"));

        assertThat(vectors).hasSize(5);
        assertThat(vectors).allSatisfy(vector -> assertThat(vector).hasSize(3));
        assertThat(calls).hasValue(3);
        assertThat(vectors.get(0)[0]).isEqualTo(1.0f);
        assertThat(vectors.get(4)[0]).isEqualTo(5.0f);
    }

    @Test
    void shouldRejectUnexpectedDimension() {
        EmbeddingModel model = new EmbeddingModel() {
            @Override
            public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
                return Response.from(List.of(Embedding.from(new float[]{1f, 2f})));
            }
        };

        EmbeddingService service = new EmbeddingService(provider(model), properties(3, 2));

        assertThatThrownBy(() -> service.embedAll(List.of("texte")))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("Dimension");
    }

    @Test
    void shouldExplainMissingApiKey() {
        @SuppressWarnings("unchecked")
        ObjectProvider<EmbeddingModel> empty = mock(ObjectProvider.class);
        when(empty.getIfAvailable()).thenReturn(null);
        EmbeddingService service = new EmbeddingService(empty, properties(3, 2));

        assertThatThrownBy(() -> service.embedAll(List.of("texte")))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("GEMINI_API_KEY");
    }

    private static float[] vector(String text) {
        float value = switch (text) {
            case "un" -> 1;
            case "deux" -> 2;
            case "trois" -> 3;
            case "quatre" -> 4;
            default -> 5;
        };
        return new float[]{value, value, value};
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<EmbeddingModel> provider(EmbeddingModel model) {
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(model);
        return provider;
    }

    private static AppProperties properties(int dimensions, int batchSize) {
        return new AppProperties(
                new AppProperties.Cors(List.of("http://localhost:5173")),
                new AppProperties.Ai(
                        "gemini",
                        "",
                        new AppProperties.Chat("gemini-2.5-flash", 0.2, 2048, Duration.ofSeconds(90)),
                        new AppProperties.Embedding(
                                "gemini-embedding-001", dimensions, "RETRIEVAL_DOCUMENT", batchSize)),
                new AppProperties.VectorStore(
                        "http://localhost:8000", Duration.ofSeconds(5),
                        "default_tenant", "default_database"),
                new AppProperties.Ingestion(15_728_640, 4, 700, 120, 2, 32),
                new AppProperties.Rag(20, 0.35, 12, 6000, 60, 0.8, 4),
                new AppProperties.Graph(true, 2, 40, 80, 12, 15, 4, 12000, true));
    }
}
