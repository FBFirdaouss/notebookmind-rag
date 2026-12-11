package com.notebookmind.notebook;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface NotebookRepository extends MongoRepository<Notebook, String> {

    Page<Notebook> findByOwnerId(String ownerId, Pageable pageable);

    Optional<Notebook> findByIdAndOwnerId(String id, String ownerId);

    long countByOwnerId(String ownerId);
}
