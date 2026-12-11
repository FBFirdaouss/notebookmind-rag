package com.notebookmind.graph;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface GraphEdgeRepository extends MongoRepository<GraphEdge, String> {

    List<GraphEdge> findByNotebookId(String notebookId);

    long countByNotebookId(String notebookId);

    void deleteByNotebookId(String notebookId);
}
