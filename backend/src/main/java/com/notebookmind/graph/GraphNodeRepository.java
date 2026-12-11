package com.notebookmind.graph;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface GraphNodeRepository extends MongoRepository<GraphNode, String> {

    List<GraphNode> findByNotebookIdOrderByNameAsc(String notebookId);

    List<GraphNode> findByNotebookId(String notebookId);

    Optional<GraphNode> findByIdAndNotebookId(String id, String notebookId);

    long countByNotebookId(String notebookId);

    void deleteByNotebookId(String notebookId);
}
