package com.notebookmind.rag;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.notebookmind.chat.ChatMode;
import com.notebookmind.chat.Conversation;
import com.notebookmind.chat.ConversationMessage;
import com.notebookmind.chat.ConversationMessageRepository;
import com.notebookmind.chat.ConversationRepository;
import com.notebookmind.chat.dto.AskQuestionRequest;
import com.notebookmind.document.Document;
import com.notebookmind.document.DocumentChunk;
import com.notebookmind.document.TestDocuments;
import com.notebookmind.graph.GraphEdge;
import com.notebookmind.graph.GraphNode;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.rag.dto.CompareRetrievalRequest;
import com.notebookmind.security.auth.RefreshToken;
import com.notebookmind.testsupport.DeterministicChatModel;
import com.notebookmind.testsupport.InMemoryVectorStore;
import com.notebookmind.testsupport.TestAiConfiguration;
import com.notebookmind.user.User;
import com.notebookmind.vectorstore.VectorStorePort;
import dev.langchain4j.model.chat.ChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours hybride complet : chat HYBRID avec graphe indexe, repli vectoriel sans graphe et
 * comparaison des trois modes de retrieval.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAiConfiguration.class)
class HybridFlowIT {

    private static final String PASSWORD = "MotDePasse123";
    private static final String QUESTION = "Que garantit le protocole TCP ?";
    private static final int MAX_ATTEMPTS = 300;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private ConversationMessageRepository messageRepository;

    @Autowired
    private VectorStorePort vectorStore;

    @Autowired
    private ChatModel chatModel;

    @BeforeEach
    void cleanDatabase() {
        mongoTemplate.remove(new Query(), User.class);
        mongoTemplate.remove(new Query(), RefreshToken.class);
        mongoTemplate.remove(new Query(), Notebook.class);
        mongoTemplate.remove(new Query(), Document.class);
        mongoTemplate.remove(new Query(), DocumentChunk.class);
        mongoTemplate.remove(new Query(), Conversation.class);
        mongoTemplate.remove(new Query(), ConversationMessage.class);
        mongoTemplate.remove(new Query(), GraphNode.class);
        mongoTemplate.remove(new Query(), GraphEdge.class);
        mongoTemplate.getDb().getCollection("fs.files").drop();
        mongoTemplate.getDb().getCollection("fs.chunks").drop();
        ((InMemoryVectorStore) vectorStore).clear();
        ((DeterministicChatModel) chatModel).reset();
    }

    @Test
    void shouldAnswerHybridWithFusedEvidenceAndCompareModes() throws Exception {
        String token = register("hybrid@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Reseaux hybrides");
        uploadAndAwaitReady(token, notebookId, "reseau.pdf", TestDocuments.pdf(
                "Le protocole TCP garantit une livraison ordonnee des octets. "
                        + "Il retransmet les segments perdus et controle la congestion.",
                "UDP ne garantit ni ordre ni livraison. "
                        + "Il est adapte au streaming et aux jeux en temps reel."));
        reindex(token, notebookId);
        awaitGraphStatus(token, notebookId, "INDEXED");

        String conversationId = createConversation(token, notebookId);
        JsonNode asked = ask(token, conversationId, QUESTION);
        JsonNode answer = awaitMessage(token, conversationId,
                asked.at("/answer/id").asText(), "COMPLETED");

        assertThat(answer.get("mode").asText()).isEqualTo("HYBRID");
        assertThat(answer.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(answer.get("grounded").asBoolean()).isTrue();
        assertThat(answer.get("content").asText()).contains("[S1]");
        assertThat(answer.get("sources")).isNotEmpty();
        assertThat(answer.at("/sources/0/filename").asText()).isEqualTo("reseau.pdf");

        JsonNode comparison = compare(token, notebookId, QUESTION);
        JsonNode modes = comparison.get("modes");
        assertThat(modes).hasSize(3);
        assertThat(comparison.get("rrfK").asInt()).isEqualTo(60);
        assertThat(comparison.get("graphWeight").asDouble()).isEqualTo(0.8);

        JsonNode rag = mode(modes, "RAG");
        assertThat(rag.get("status").asText()).isEqualTo("OK");
        assertThat(rag.get("vectorUsed").asBoolean()).isTrue();
        assertThat(rag.get("graphUsed").asBoolean()).isFalse();
        assertThat(rag.get("chunkCount").asInt()).isPositive();

        JsonNode graph = mode(modes, "GRAPH_RAG");
        assertThat(graph.get("status").asText()).isEqualTo("OK");
        assertThat(graph.get("vectorUsed").asBoolean()).isFalse();
        assertThat(graph.get("graphUsed").asBoolean()).isTrue();
        assertThat(graph.get("factCount").asInt()).isPositive();

        JsonNode hybrid = mode(modes, "HYBRID");
        assertThat(hybrid.get("status").asText()).isEqualTo("OK");
        assertThat(hybrid.get("vectorUsed").asBoolean()).isTrue();
        assertThat(hybrid.get("graphUsed").asBoolean()).isTrue();
        assertThat(hybrid.get("chunkCount").asInt()).isPositive();
        assertThat(hybrid.get("factCount").asInt()).isPositive();
    }

    @Test
    void shouldFallBackToVectorWhenGraphIsNotIndexedAndIsolateComparison() throws Exception {
        String token = register("hybrid-vector@test.local").get("accessToken").asText();
        String otherToken = register("hybrid-intrus@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Sans graphe");
        uploadAndAwaitReady(token, notebookId, "cours.pdf", TestDocuments.pdf(
                "Le protocole TCP garantit une livraison ordonnee des octets."));

        String conversationId = createConversation(token, notebookId);
        JsonNode asked = ask(token, conversationId, QUESTION);
        JsonNode answer = awaitMessage(token, conversationId,
                asked.at("/answer/id").asText(), "COMPLETED");
        assertThat(answer.get("mode").asText()).isEqualTo("HYBRID");
        assertThat(answer.get("grounded").asBoolean()).isTrue();
        assertThat(answer.get("sources")).isNotEmpty();

        JsonNode comparison = compare(token, notebookId, QUESTION);
        JsonNode modes = comparison.get("modes");
        assertThat(mode(modes, "RAG").get("status").asText()).isEqualTo("OK");
        assertThat(mode(modes, "GRAPH_RAG").get("status").asText())
                .isEqualTo("GRAPH_NOT_INDEXED");
        JsonNode hybrid = mode(modes, "HYBRID");
        assertThat(hybrid.get("status").asText()).isEqualTo("OK");
        assertThat(hybrid.get("vectorUsed").asBoolean()).isTrue();
        assertThat(hybrid.get("graphUsed").asBoolean()).isFalse();

        mockMvc.perform(post("/api/v1/notebooks/{notebookId}/retrieval/compare", notebookId)
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CompareRetrievalRequest(QUESTION))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));
    }

    private JsonNode mode(JsonNode modes, String expected) {
        for (JsonNode mode : modes) {
            if (expected.equals(mode.get("mode").asText())) {
                return mode;
            }
        }
        throw new AssertionError("Mode " + expected + " absent de la comparaison.");
    }

    private JsonNode compare(String token, String notebookId, String question) throws Exception {
        MvcResult result = mockMvc.perform(
                        post("/api/v1/notebooks/{notebookId}/retrieval/compare", notebookId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                        new CompareRetrievalRequest(question))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private void reindex(String token, String notebookId) throws Exception {
        mockMvc.perform(post("/api/v1/notebooks/{notebookId}/graph/reindex", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isAccepted());
    }

    private JsonNode awaitGraphStatus(String token, String notebookId, String expected)
            throws Exception {
        JsonNode last = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            MvcResult result = mockMvc.perform(
                            get("/api/v1/notebooks/{notebookId}/graph", notebookId)
                                    .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            last = objectMapper.readTree(result.getResponse().getContentAsString());
            String status = last.get("status").asText();
            if (expected.equals(status)) {
                return last;
            }
            if ("FAILED".equals(status)) {
                throw new AssertionError("Indexation du graphe en echec.");
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Statut de graphe " + expected + " non atteint. Dernier : "
                + (last == null ? "aucun" : last.get("status").asText()));
    }

    private JsonNode ask(String token, String conversationId, String question) throws Exception {
        AskQuestionRequest request = new AskQuestionRequest(question, ChatMode.HYBRID, null);
        MvcResult result = mockMvc.perform(
                        post("/api/v1/conversations/{conversationId}/messages", conversationId)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode awaitMessage(String token,
                                  String conversationId,
                                  String messageId,
                                  String expectedStatus) throws Exception {
        JsonNode last = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            MvcResult result = mockMvc.perform(get(
                            "/api/v1/conversations/{conversationId}/messages/{messageId}",
                            conversationId, messageId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            last = objectMapper.readTree(result.getResponse().getContentAsString());
            String current = last.get("status").asText();
            if (expectedStatus.equals(current)) {
                return last;
            }
            if ("COMPLETED".equals(expectedStatus) && "FAILED".equals(current)) {
                throw new AssertionError("Generation en echec : "
                        + last.path("errorCode").asText() + " - "
                        + last.path("errorMessage").asText());
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Statut " + expectedStatus + " non atteint. Dernier statut : "
                + (last == null ? "aucun" : last.get("status").asText()));
    }

    private void uploadAndAwaitReady(String token,
                                     String notebookId,
                                     String filename,
                                     byte[] content) throws Exception {
        MvcResult uploaded = mockMvc.perform(multipart(
                        "/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .file(new MockMultipartFile("file", filename,
                                MediaType.APPLICATION_OCTET_STREAM_VALUE, content))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        String documentId = objectMapper.readTree(uploaded.getResponse().getContentAsString())
                .get("id").asText();
        awaitDocumentReady(token, notebookId, documentId);
    }

    private void awaitDocumentReady(String token, String notebookId, String documentId)
            throws Exception {
        JsonNode last = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            MvcResult result = mockMvc.perform(get(
                            "/api/v1/notebooks/{notebookId}/documents/{documentId}/status",
                            notebookId, documentId)
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andReturn();
            last = objectMapper.readTree(result.getResponse().getContentAsString());
            String status = last.get("status").asText();
            if ("READY".equals(status)) {
                return;
            }
            if ("FAILED".equals(status)) {
                throw new AssertionError("Ingestion en echec : "
                        + last.path("errorCode").asText() + " - "
                        + last.path("errorMessage").asText());
            }
            Thread.sleep(50);
        }
        throw new AssertionError("Document non pret. Dernier statut : "
                + (last == null ? "aucun" : last.get("status").asText()));
    }

    private String createConversation(String token, String notebookId) throws Exception {
        MvcResult result = mockMvc.perform(post(
                        "/api/v1/notebooks/{notebookId}/conversations", notebookId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("id").asText();
    }

    private JsonNode register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", PASSWORD,
                                "displayName", "Etudiant Test"))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String createNotebook(String token, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/notebooks")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("title", title))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }
}
