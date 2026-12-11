package com.notebookmind.rag;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.embedding.EmbeddingService;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.vectorstore.VectorSearchHit;
import com.notebookmind.vectorstore.VectorStorePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Recherche vectorielle des passages pertinents pour une question.
 *
 * <p>La question est vectorisee avec le meme modele que les documents, puis Chroma renvoie les
 * chunks les plus proches. Les resultats sont filtres par score, bornes en nombre et en taille de
 * contexte afin de maitriser le cout et la latence Gemini.</p>
 */
@Service
public class VectorRetrievalService {

    private static final Logger log = LoggerFactory.getLogger(VectorRetrievalService.class);
    private static final int MAX_EXCERPT_LENGTH = 2_000;

    private final EmbeddingService embeddingService;
    private final VectorStorePort vectorStore;
    private final AppProperties.Rag rag;

    public VectorRetrievalService(EmbeddingService embeddingService,
                                  VectorStorePort vectorStore,
                                  AppProperties properties) {
        this.embeddingService = embeddingService;
        this.vectorStore = vectorStore;
        this.rag = properties.rag();
    }

    /**
     * Retourne les passages retenus, du plus proche au moins proche. Liste vide si aucun passage
     * ne depasse le seuil : l'appelant doit alors refuser de repondre plutot qu'inventer.
     */
    public List<RetrievedPassage> retrieve(Notebook notebook, String question) {
        float[] queryEmbedding = embeddingService.embedAll(List.of(question)).get(0);
        List<VectorSearchHit> hits = vectorStore.search(
                notebook.getChromaCollection(),
                queryEmbedding,
                rag.vectorTopK(),
                rag.minScore());

        int charBudget = rag.maxContextTokens() * 4;
        List<RetrievedPassage> passages = new ArrayList<>();
        int usedChars = 0;
        for (VectorSearchHit hit : hits) {
            if (passages.size() >= rag.maxContextChunks()) {
                break;
            }
            String text = hit.text() == null ? "" : hit.text().strip();
            if (text.isEmpty()) {
                continue;
            }
            if (!passages.isEmpty() && usedChars + text.length() > charBudget) {
                break;
            }
            passages.add(new RetrievedPassage(
                    hit.id(),
                    stringMeta(hit.metadata(), "documentId"),
                    stringMeta(hit.metadata(), "filename"),
                    integerMeta(hit.metadata(), "pageStart"),
                    integerMeta(hit.metadata(), "pageEnd"),
                    truncate(text),
                    hit.score()));
            usedChars += text.length();
        }
        log.debug("Question {} : {} chunk(s) recupere(s) sur {} resultat(s).",
                notebook.getId(), passages.size(), hits.size());
        return passages;
    }

    private static String stringMeta(Map<String, Object> metadata, String key) {
        Object value = metadata == null ? null : metadata.get(key);
        return value == null ? null : value.toString();
    }

    private static Integer integerMeta(Map<String, Object> metadata, String key) {
        Object value = metadata == null ? null : metadata.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.valueOf(text);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static String truncate(String text) {
        return text.length() <= MAX_EXCERPT_LENGTH
                ? text
                : text.substring(0, MAX_EXCERPT_LENGTH);
    }
}
