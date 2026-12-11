package com.notebookmind.testsupport;

import com.notebookmind.vectorstore.VectorChunk;
import com.notebookmind.vectorstore.VectorSearchHit;
import com.notebookmind.vectorstore.VectorStorePort;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Index vectoriel en memoire pour les tests d'integration : meme contrat que Chroma, sans
 * dependance a un serveur externe. Les tests Chroma dedies utilisent le vrai adaptateur.
 */
public final class InMemoryVectorStore implements VectorStorePort {

    private final Map<String, Map<String, VectorChunk>> collections = new ConcurrentHashMap<>();

    @Override
    public void upsert(String collectionName, java.util.List<VectorChunk> chunks) {
        Map<String, VectorChunk> collection =
                collections.computeIfAbsent(collectionName, name -> new ConcurrentHashMap<>());
        chunks.forEach(chunk -> collection.put(chunk.id(), chunk));
    }

    @Override
    public List<VectorSearchHit> search(String collectionName,
                                        float[] queryEmbedding,
                                        int maxResults,
                                        double minScore) {
        Map<String, VectorChunk> collection = collections.get(collectionName);
        if (collection == null || collection.isEmpty()) {
            return List.of();
        }
        return collection.values().stream()
                .map(chunk -> new VectorSearchHit(
                        chunk.id(),
                        relevance(queryEmbedding, chunk.embedding()),
                        chunk.text(),
                        chunk.metadata()))
                .filter(hit -> hit.score() >= minScore)
                .sorted(Comparator.comparingDouble(VectorSearchHit::score).reversed())
                .limit(maxResults)
                .toList();
    }

    private static double relevance(float[] query, float[] document) {
        if (query == null || document == null || query.length != document.length) {
            return 0.0;
        }
        double dot = 0;
        double queryNorm = 0;
        double documentNorm = 0;
        for (int index = 0; index < query.length; index++) {
            dot += query[index] * document[index];
            queryNorm += query[index] * query[index];
            documentNorm += document[index] * document[index];
        }
        if (queryNorm == 0 || documentNorm == 0) {
            return 0.0;
        }
        double cosine = dot / (Math.sqrt(queryNorm) * Math.sqrt(documentNorm));
        return (cosine + 1.0) / 2.0;
    }

    @Override
    public void deleteDocument(String collectionName, String documentId) {
        Map<String, VectorChunk> collection = collections.get(collectionName);
        if (collection != null) {
            collection.entrySet().removeIf(entry ->
                    documentId.equals(entry.getValue().metadata().get("documentId")));
        }
    }

    @Override
    public void deleteCollection(String collectionName) {
        collections.remove(collectionName);
    }

    public void clear() {
        collections.clear();
    }

    public int count(String collectionName) {
        Map<String, VectorChunk> collection = collections.get(collectionName);
        return collection == null ? 0 : collection.size();
    }

    public int totalCount() {
        return collections.values().stream().mapToInt(Map::size).sum();
    }
}
