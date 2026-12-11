package com.notebookmind.testsupport;

import com.notebookmind.vectorstore.VectorChunk;
import com.notebookmind.vectorstore.VectorStorePort;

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
