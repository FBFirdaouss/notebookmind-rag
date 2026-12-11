package com.notebookmind.document;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface DocumentRepository extends MongoRepository<Document, String> {

    List<Document> findByNotebookIdAndOwnerIdOrderByCreatedAtAsc(String notebookId, String ownerId);

    Optional<Document> findByIdAndNotebookIdAndOwnerId(String id, String notebookId, String ownerId);

    boolean existsByNotebookIdAndSha256(String notebookId, String sha256);

    long countByNotebookId(String notebookId);
}
