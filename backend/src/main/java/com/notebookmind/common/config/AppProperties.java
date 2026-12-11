package com.notebookmind.common.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

/**
 * Configuration applicative centralisee.
 *
 * <p>Toutes les valeurs sont surchargeables par variables d'environnement (voir application.yml).
 * La validation est effectuee au demarrage : une configuration incoherente bloque l'application
 * plutot que de provoquer des erreurs differees a l'execution.</p>
 */
@ConfigurationProperties(prefix = "app")
@Validated
public record AppProperties(
        @Valid Cors cors,
        @Valid Ai ai,
        @Valid VectorStore vectorStore,
        @Valid Ingestion ingestion,
        @Valid Rag rag,
        @Valid Graph graph
) {

    public record Cors(@NotEmpty List<String> allowedOrigins) {
    }

    public record Ai(
            @NotBlank String provider,
            String apiKey,
            @Valid Chat chat,
            @Valid Embedding embedding
    ) {
    }

    public record Chat(
            @NotBlank String model,
            @DecimalMin("0.0") @DecimalMax("1.0") double temperature,
            @Min(64) @Max(8192) int maxOutputTokens,
            @NotNull Duration timeout
    ) {
    }

    public record Embedding(
            @NotBlank String model,
            @Min(64) @Max(4096) int dimensions,
            @NotBlank String taskType,
            @Min(1) @Max(128) int batchSize
    ) {
    }

    public record VectorStore(
            @NotBlank String chromaUrl,
            @NotNull Duration timeout,
            @NotBlank String tenant,
            @NotBlank String database
    ) {
    }

    public record Ingestion(
            @Min(1024) long maxFileSizeBytes,
            @Min(1) @Max(10) int maxDocumentsPerNotebook,
            @Min(100) int chunkSizeTokens,
            @Min(0) int chunkOverlapTokens,
            @Min(1) @Max(8) int workerConcurrency,
            @Min(1) int queueCapacity
    ) {
        public Ingestion {
            if (chunkOverlapTokens >= chunkSizeTokens) {
                throw new IllegalArgumentException(
                        "chunkOverlapTokens doit etre strictement inferieur a chunkSizeTokens.");
            }
        }
    }

    public record Rag(
            @Min(1) int vectorTopK,
            @DecimalMin("0.0") @DecimalMax("1.0") double minScore,
            @Min(1) int maxContextChunks,
            @Min(500) int maxContextTokens,
            @Min(1) int rrfK,
            @DecimalMin("0.0") @DecimalMax("1.0") double graphWeight,
            @Min(0) int historyTurns
    ) {
    }

    public record Graph(
            boolean enabled,
            @Min(1) @Max(4) int maxHopDepth,
            @Min(1) int maxNodes,
            @Min(1) int maxEdges,
            @Min(1) int maxEntitiesPerChunk,
            @Min(1) int maxRelationsPerChunk,
            @Min(1) @Max(16) int chunkBatchSize,
            @Min(1_000) int maxCharsPerCall,
            boolean autoIndex
    ) {
    }
}
