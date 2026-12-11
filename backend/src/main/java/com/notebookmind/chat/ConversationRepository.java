package com.notebookmind.chat;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ConversationRepository extends MongoRepository<Conversation, String> {

    Optional<Conversation> findByIdAndOwnerId(String id, String ownerId);

    Optional<Conversation> findByIdAndNotebookIdAndOwnerId(String id, String notebookId, String ownerId);

    Page<Conversation> findByNotebookIdAndOwnerId(String notebookId, String ownerId, Pageable pageable);

    List<Conversation> findByNotebookIdAndOwnerId(String notebookId, String ownerId);

    long countByNotebookId(String notebookId);

    void deleteByNotebookIdAndOwnerId(String notebookId, String ownerId);
}
