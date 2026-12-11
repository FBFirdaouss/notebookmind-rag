package com.notebookmind.document;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface DocumentChunkRepository extends MongoRepository<DocumentChunk, String> {

    List<DocumentChunk> findByNotebookIdAndDocumentIdOrderByChunkIndexAsc(String notebookId, String documentId);

    List<DocumentChunk> findByNotebookIdOrderByDocumentIdAscChunkIndexAsc(String notebookId);

    long deleteByNotebookIdAndDocumentId(String notebookId, String documentId);

    long deleteByNotebookId(String notebookId);

    long countByNotebookIdAndDocumentId(String notebookId, String documentId);
}
