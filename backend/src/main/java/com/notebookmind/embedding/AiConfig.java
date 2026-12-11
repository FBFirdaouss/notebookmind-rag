package com.notebookmind.embedding;

import com.notebookmind.common.config.AppProperties;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.googleai.GoogleAiEmbeddingModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Creation du modele d'embeddings Gemini.
 *
 * <p>Le bean n'existe que si une cle API est fournie. Cela permet de demarrer l'application et
 * de consulter les notebooks sans cle, tout en refusant clairement l'ingestion si la cle
 * manque.</p>
 */
@Configuration
public class AiConfig {

    @Bean
    @ConditionalOnExpression("'${app.ai.api-key:}' != ''")
    public EmbeddingModel googleAiEmbeddingModel(AppProperties properties) {
        AppProperties.Embedding embedding = properties.ai().embedding();
        return GoogleAiEmbeddingModel.builder()
                .apiKey(properties.ai().apiKey())
                .modelName(embedding.model())
                .outputDimensionality(embedding.dimensions())
                .taskType(taskType(embedding.taskType()))
                .timeout(Duration.ofSeconds(60))
                .maxRetries(3)
                .build();
    }

    @Bean
    @ConditionalOnExpression("'${app.ai.api-key:}' != ''")
    public ChatModel googleAiChatModel(AppProperties properties) {
        AppProperties.Chat chat = properties.ai().chat();
        return GoogleAiGeminiChatModel.builder()
                .apiKey(properties.ai().apiKey())
                .modelName(chat.model())
                .temperature(chat.temperature())
                .maxOutputTokens(chat.maxOutputTokens())
                .timeout(chat.timeout())
                .maxRetries(3)
                .build();
    }

    private static GoogleAiEmbeddingModel.TaskType taskType(String value) {
        try {
            return GoogleAiEmbeddingModel.TaskType.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "app.ai.embedding.task-type invalide : " + value, exception);
        }
    }
}
