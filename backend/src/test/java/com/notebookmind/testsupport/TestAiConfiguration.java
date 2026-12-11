package com.notebookmind.testsupport;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.vectorstore.VectorStorePort;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Remplace Gemini et Chroma par des doubles deterministes dans les tests d'integration.
 * L'adaptateur Chroma reel est verifie separement par {@code ChromaVectorStoreIT}.
 */
@TestConfiguration
public class TestAiConfiguration {

    @Bean
    @Primary
    public EmbeddingModel testEmbeddingModel(AppProperties properties) {
        return new DeterministicEmbeddingModel(properties.ai().embedding().dimensions());
    }

    @Bean
    @Primary
    public VectorStorePort inMemoryVectorStore() {
        return new InMemoryVectorStore();
    }

    @Bean
    @Primary
    public ChatModel testChatModel() {
        return new DeterministicChatModel();
    }
}
