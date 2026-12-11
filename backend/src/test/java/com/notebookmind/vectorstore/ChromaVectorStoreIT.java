package com.notebookmind.vectorstore;

import com.notebookmind.common.config.AppProperties;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.chroma.ChromaApiVersion;
import dev.langchain4j.store.embedding.chroma.ChromaEmbeddingStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Verification de l'adaptateur Chroma reel (API v2).
 *
 * <p>Le test est ignore si Chroma n'est pas joignable : {@code mvn verify} reste executable sur
 * une machine sans Chroma. Pour l'executer :
 * {@code scripts/start-chroma.ps1} puis {@code mvn verify}.</p>
 */
class ChromaVectorStoreIT {

    private final String collection = "nb_it_" + UUID.randomUUID().toString().replace("-", "");

    private AppProperties properties;
    private ChromaVectorStore vectorStore;

    @BeforeEach
    void setUp() {
        properties = properties();
        assumeTrue(chromaAvailable(properties.vectorStore().chromaUrl()),
                "ChromaDB n'est pas joignable sur " + properties.vectorStore().chromaUrl());
        vectorStore = new ChromaVectorStore(properties);
    }

    @AfterEach
    void cleanUp() {
        if (vectorStore != null) {
            try {
                vectorStore.deleteCollection(collection);
            } catch (RuntimeException ignored) {
                // Nettoyage au mieux : le nom de collection est unique par execution.
            }
        }
    }

    @Test
    void shouldUpsertSearchFilterAndDelete() {
        vectorStore.upsert(collection, List.of(
                new VectorChunk("c1", vector(1, 0, 0, 0), "TCP garantit la livraison.",
                        Map.of("documentId", "d1", "chunkIndex", 0)),
                new VectorChunk("c2", vector(0, 1, 0, 0), "UDP privilegie la latence.",
                        Map.of("documentId", "d2", "chunkIndex", 0))));

        ChromaEmbeddingStore store = directStore();
        List<EmbeddingMatch<TextSegment>> matches = store.search(EmbeddingSearchRequest.builder()
                        .queryEmbedding(Embedding.from(vector(1, 0, 0, 0)))
                        .maxResults(10)
                        .minScore(0.0)
                        .build())
                .matches();

        assertThat(matches).hasSize(2);
        assertThat(matches.get(0).embedded().text()).isEqualTo("TCP garantit la livraison.");
        assertThat(matches.get(0).embedded().metadata().getString("documentId")).isEqualTo("d1");

        vectorStore.deleteDocument(collection, "d1");

        List<EmbeddingMatch<TextSegment>> remaining = store.search(EmbeddingSearchRequest.builder()
                        .queryEmbedding(Embedding.from(vector(1, 0, 0, 0)))
                        .maxResults(10)
                        .minScore(0.0)
                        .build())
                .matches();
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).embedded().metadata().getString("documentId")).isEqualTo("d2");

        vectorStore.deleteCollection(collection);

        assertThat(collectionStatus(collection))
                .as("la collection doit etre reellement supprimee de Chroma")
                .isEqualTo(404);

        // Le cache interne doit etre invalide : un nouvel upsert recree la collection.
        vectorStore.upsert(collection, List.of(
                new VectorChunk("c3", vector(0, 0, 1, 0), "HTTP est sans etat.",
                        Map.of("documentId", "d3", "chunkIndex", 0))));

        List<EmbeddingMatch<TextSegment>> recreated = directStore()
                .search(EmbeddingSearchRequest.builder()
                        .queryEmbedding(Embedding.from(vector(0, 0, 1, 0)))
                        .maxResults(10)
                        .minScore(0.0)
                        .build())
                .matches();
        assertThat(recreated).hasSize(1);
        assertThat(recreated.get(0).embedded().metadata().getString("documentId")).isEqualTo("d3");
    }

    private int collectionStatus(String name) {
        AppProperties.VectorStore config = properties.vectorStore();
        String url = config.chromaUrl()
                + "/api/v2/tenants/" + config.tenant()
                + "/databases/" + config.database()
                + "/collections/" + name;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            return HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.discarding())
                    .statusCode();
        } catch (Exception exception) {
            throw new IllegalStateException("Chroma injoignable : " + url, exception);
        }
    }

    private ChromaEmbeddingStore directStore() {
        AppProperties.VectorStore config = properties.vectorStore();
        return ChromaEmbeddingStore.builder()
                .apiVersion(ChromaApiVersion.V2)
                .baseUrl(config.chromaUrl())
                .tenantName(config.tenant())
                .databaseName(config.database())
                .collectionName(collection)
                .timeout(config.timeout())
                .build();
    }

    private static boolean chromaAvailable(String baseUrl) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl + "/api/v2/heartbeat"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            int status = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.discarding())
                    .statusCode();
            return status == 200;
        } catch (Exception exception) {
            return false;
        }
    }

    private static float[] vector(float... values) {
        return values;
    }

    private static AppProperties properties() {
        return new AppProperties(
                new AppProperties.Cors(List.of("http://localhost:5173")),
                new AppProperties.Ai(
                        "gemini",
                        "",
                        new AppProperties.Chat("gemini-2.5-flash", 0.2, 2048, Duration.ofSeconds(90)),
                        new AppProperties.Embedding(
                                "gemini-embedding-001", 768, "RETRIEVAL_DOCUMENT", 32)),
                new AppProperties.VectorStore(
                        "http://127.0.0.1:8000", Duration.ofSeconds(10),
                        "default_tenant", "default_database"),
                new AppProperties.Ingestion(15_728_640, 4, 700, 120, 2, 32),
                new AppProperties.Rag(20, 0.35, 12, 6000, 60, 0.8, 4),
                new AppProperties.Graph(true, 2, 40, 80, 12, 15, 4, 12000, true));
    }
}
