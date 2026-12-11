package com.notebookmind.vectorstore;

import com.notebookmind.common.config.AppProperties;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingSearchRequest;
import dev.langchain4j.store.embedding.EmbeddingSearchResult;
import dev.langchain4j.store.embedding.chroma.ChromaApiVersion;
import dev.langchain4j.store.embedding.chroma.ChromaEmbeddingStore;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static dev.langchain4j.store.embedding.filter.MetadataFilterBuilder.metadataKey;

/**
 * Adaptateur ChromaDB.
 *
 * <p>Une collection par notebook ({@code nb_<id>}), creee a la demande. Le client LangChain4j
 * utilise l'API v2 de Chroma 1.x. Les ecritures sont decoupees en lots pour borner la taille des
 * requetes HTTP.</p>
 */
@Component
public class ChromaVectorStore implements VectorStorePort {

    private static final int UPSERT_BATCH_SIZE = 64;

    private final String baseUrl;
    private final String tenant;
    private final String database;
    private final Duration timeout;
    private final HttpClient httpClient;
    private final Map<String, ChromaEmbeddingStore> stores = new ConcurrentHashMap<>();

    public ChromaVectorStore(AppProperties properties) {
        AppProperties.VectorStore config = properties.vectorStore();
        this.baseUrl = stripTrailingSlash(config.chromaUrl());
        this.tenant = config.tenant();
        this.database = config.database();
        this.timeout = config.timeout();
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(config.timeout())
                .build();
    }

    @Override
    public void upsert(String collectionName, List<VectorChunk> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        try {
            ChromaEmbeddingStore store = storeFor(collectionName);
            for (int start = 0; start < chunks.size(); start += UPSERT_BATCH_SIZE) {
                int end = Math.min(start + UPSERT_BATCH_SIZE, chunks.size());
                List<VectorChunk> batch = chunks.subList(start, end);

                List<String> ids = new ArrayList<>(batch.size());
                List<Embedding> embeddings = new ArrayList<>(batch.size());
                List<TextSegment> segments = new ArrayList<>(batch.size());
                for (VectorChunk chunk : batch) {
                    ids.add(chunk.id());
                    embeddings.add(Embedding.from(chunk.embedding()));
                    segments.add(TextSegment.from(chunk.text(), Metadata.from(chunk.metadata())));
                }
                store.addAll(ids, embeddings, segments);
            }
        } catch (RuntimeException exception) {
            throw new VectorStoreException(
                    "Indexation Chroma impossible pour la collection " + collectionName + ".",
                    exception);
        }
    }

    @Override
    public List<VectorSearchHit> search(String collectionName,
                                        float[] queryEmbedding,
                                        int maxResults,
                                        double minScore) {
        try {
            if (!collectionExists(collectionName)) {
                stores.remove(collectionName);
                return List.of();
            }
            EmbeddingSearchResult<TextSegment> result = storeFor(collectionName).search(
                    EmbeddingSearchRequest.builder()
                            .queryEmbedding(Embedding.from(queryEmbedding))
                            .maxResults(maxResults)
                            .minScore(minScore)
                            .build());
            return result.matches().stream()
                    .map(ChromaVectorStore::toHit)
                    .toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new VectorStoreException(
                    "Recherche vectorielle interrompue pour la collection " + collectionName + ".",
                    exception);
        } catch (IOException | RuntimeException exception) {
            throw new VectorStoreException(
                    "Recherche vectorielle impossible pour la collection " + collectionName + ".",
                    exception);
        }
    }

    private static VectorSearchHit toHit(EmbeddingMatch<TextSegment> match) {
        TextSegment segment = match.embedded();
        return new VectorSearchHit(
                match.embeddingId(),
                match.score() == null ? 0.0 : match.score(),
                segment == null ? "" : segment.text(),
                segment == null ? Map.of() : segment.metadata().toMap());
    }

    @Override
    public void deleteDocument(String collectionName, String documentId) {
        try {
            // Ne cree pas de collection vide lorsqu'un document n'a jamais ete indexe.
            if (!collectionExists(collectionName)) {
                stores.remove(collectionName);
                return;
            }
            storeFor(collectionName).removeAll(metadataKey("documentId").isEqualTo(documentId));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new VectorStoreException(
                    "Suppression des vecteurs du document " + documentId + " interrompue.", exception);
        } catch (IOException | RuntimeException exception) {
            throw new VectorStoreException(
                    "Suppression des vecteurs du document " + documentId + " impossible.", exception);
        }
    }

    /**
     * Supprime reellement la collection (et non un simple vidage suivi d'une recreation, qui
     * laisserait une collection vide et changerait son identifiant interne).
     *
     * <p>Une collection absente (404) est consideree comme deja supprimee : l'operation est
     * idempotente, ce qui couvre les notebooks n'ayant jamais recu de document.</p>
     */
    @Override
    public void deleteCollection(String collectionName) {
        try {
            HttpRequest request = HttpRequest.newBuilder(collectionUri(collectionName))
                    .timeout(timeout)
                    .DELETE()
                    .build();
            int status = httpClient
                    .send(request, HttpResponse.BodyHandlers.discarding())
                    .statusCode();
            stores.remove(collectionName);
            if (status == 404 || (status >= 200 && status < 300)) {
                return;
            }
            throw new VectorStoreException(
                    "Suppression de la collection Chroma " + collectionName
                            + " refusee (HTTP " + status + ").");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new VectorStoreException(
                    "Suppression de la collection Chroma " + collectionName + " interrompue.",
                    exception);
        } catch (IOException exception) {
            throw new VectorStoreException(
                    "Suppression de la collection Chroma " + collectionName + " impossible.",
                    exception);
        }
    }

    private boolean collectionExists(String collectionName) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(collectionUri(collectionName))
                .timeout(timeout)
                .GET()
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
    }

    private URI collectionUri(String collectionName) {
        return URI.create(baseUrl
                + "/api/v2/tenants/" + encode(tenant)
                + "/databases/" + encode(database)
                + "/collections/" + encode(collectionName));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private ChromaEmbeddingStore storeFor(String collectionName) {
        return stores.computeIfAbsent(collectionName, name -> ChromaEmbeddingStore.builder()
                .apiVersion(ChromaApiVersion.V2)
                .baseUrl(baseUrl)
                .tenantName(tenant)
                .databaseName(database)
                .collectionName(name)
                .timeout(timeout)
                .build());
    }
}
