package com.notebookmind.graph;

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
import com.notebookmind.notebook.Notebook;
import com.notebookmind.rag.RagPromptBuilder;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours GraphRAG complet sur MongoDB reel : reindexation explicite du graphe, exploration,
 * chat source, refus sans couverture, isolation, cascade et etat non pret.
 *
 * <p>L'auto-indexation est desactivee dans le profil de test : chaque test pilote la
 * reindexation, ce qui evite de melanger ingestion et extraction. Gemini est remplace par
 * {@link DeterministicChatModel}, qui renvoie un graphe stable.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAiConfiguration.class)
class GraphFlowIT {

    private static final String PASSWORD = "MotDePasse123";
    private static final int MAX_ATTEMPTS = 300;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private GraphNodeRepository nodeRepository;

    @Autowired
    private GraphEdgeRepository edgeRepository;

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
    void shouldIndexExploreAndAnswerWithGraphEvidence() throws Exception {
        String token = register("graph@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Reseaux");
        uploadAndAwaitReady(token, notebookId, "reseau.pdf", TestDocuments.pdf(
                "Le protocole TCP garantit une livraison ordonnee des octets. "
                        + "Il retransmet les segments perdus et controle la congestion.",
                "UDP ne garantit ni ordre ni livraison. "
                        + "Il est adapte au streaming et aux jeux en temps reel."));

        JsonNode before = getGraph(token, notebookId);
        assertThat(before.get("status").asText()).isEqualTo("NOT_INDEXED");
        assertThat(before.get("nodeCount").asInt()).isZero();

        JsonNode accepted = reindex(token, notebookId);
        assertThat(accepted.get("status").asText()).isIn("INDEXING", "INDEXED");

        JsonNode graph = awaitGraphStatus(token, notebookId, "INDEXED");
        assertThat(graph.get("nodeCount").asInt()).isGreaterThanOrEqualTo(4);
        assertThat(graph.get("edgeCount").asInt()).isGreaterThanOrEqualTo(3);
        assertThat(graph.get("truncated").asBoolean()).isFalse();
        assertThat(graph.get("nodes")).anySatisfy(node ->
                assertThat(node.get("name").asText()).isEqualTo("TCP"));
        assertThat(graph.get("edges")).anySatisfy(edge ->
                assertThat(edge.get("type").asText()).isEqualTo("GARANTIT"));

        JsonNode search = search(token, notebookId, "TCP");
        assertThat(search.get("nodes")).anySatisfy(node ->
                assertThat(node.get("name").asText()).isEqualTo("TCP"));
        String tcpId = search.get("nodes").get(0).get("id").asText();

        JsonNode neighborhood = neighborhood(token, notebookId, tcpId, 1);
        assertThat(neighborhood.get("entityId").asText()).isEqualTo(tcpId);
        assertThat(neighborhood.get("nodeCount").asInt()).isGreaterThanOrEqualTo(2);
        assertThat(neighborhood.get("edges").size()).isGreaterThanOrEqualTo(1);
        assertThat(neighborhood.get("nodes")).anySatisfy(node ->
                assertThat(node.get("name").asText()).isEqualTo("Ordre de livraison"));

        String conversationId = createConversation(token, notebookId);
        JsonNode asked = ask(token, conversationId, "Que garantit le protocole TCP ?");
        JsonNode answer = awaitMessage(token, conversationId,
                asked.at("/answer/id").asText(), "COMPLETED");
        assertThat(answer.get("mode").asText()).isEqualTo("GRAPH_RAG");
        assertThat(answer.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(answer.get("grounded").asBoolean()).isTrue();
        assertThat(answer.get("content").asText()).contains("[S1]");
        assertThat(answer.get("sources")).isNotEmpty();
        assertThat(answer.at("/sources/0/filename").asText()).isEqualTo("reseau.pdf");
        assertThat(answer.at("/sources/0/excerpt").asText()).isNotBlank();

        JsonNode refused = ask(token, conversationId,
                "Quelle est la capitale de la France ?");
        JsonNode refusal = awaitMessage(token, conversationId,
                refused.at("/answer/id").asText(), "COMPLETED");
        assertThat(refusal.get("grounded").asBoolean()).isFalse();
        assertThat(refusal.get("content").asText()).isEqualTo(RagPromptBuilder.NO_ANSWER);
        assertThat(refusal.get("sources")).isEmpty();
    }

    @Test
    void shouldFailGraphRagWhenGraphIsNotIndexed() throws Exception {
        String token = register("notready@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Sans graphe");
        uploadAndAwaitReady(token, notebookId, "cours.pdf",
                TestDocuments.pdf("Le protocole TCP garantit une livraison ordonnee."));
        String conversationId = createConversation(token, notebookId);

        JsonNode asked = ask(token, conversationId, "Que garantit TCP ?");
        JsonNode failed = awaitMessage(token, conversationId,
                asked.at("/answer/id").asText(), "FAILED");
        assertThat(failed.get("errorCode").asText()).isEqualTo("GRAPH_NOT_INDEXED");
        assertThat(failed.has("content")).isFalse();
    }

    @Test
    void shouldIsolateGraphAndCascadeDeleteWithNotebook() throws Exception {
        String ownerToken = register("graph-owner@test.local").get("accessToken").asText();
        String otherToken = register("graph-intrus@test.local").get("accessToken").asText();
        String notebookId = createNotebook(ownerToken, "Graphe prive");
        uploadAndAwaitReady(ownerToken, notebookId, "prive.pdf",
                TestDocuments.pdf("Le protocole TCP garantit une livraison ordonnee."));
        reindex(ownerToken, notebookId);
        JsonNode graph = awaitGraphStatus(ownerToken, notebookId, "INDEXED");
        String entityId = graph.at("/nodes/0/id").asText();
        assertThat(nodeRepository.countByNotebookId(notebookId)).isGreaterThan(0);
        assertThat(edgeRepository.countByNotebookId(notebookId)).isGreaterThan(0);

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/graph", notebookId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/graph/search", notebookId)
                        .param("q", "TCP")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/graph/entities/{entityId}",
                        notebookId, entityId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/notebooks/{notebookId}/graph/reindex", notebookId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}", notebookId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isNoContent());

        assertThat(nodeRepository.countByNotebookId(notebookId)).isZero();
        assertThat(edgeRepository.countByNotebookId(notebookId)).isZero();
    }

    @Test
    void shouldRejectUnknownEntityAndBlankSearch() throws Exception {
        String token = register("graph-errors@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Erreurs");

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/graph/entities/{entityId}",
                        notebookId, "inconnue")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("GRAPH_ENTITY_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/graph/search", notebookId)
                        .param("q", "   ")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private JsonNode getGraph(String token, String notebookId) throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/v1/notebooks/{notebookId}/graph", notebookId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode awaitGraphStatus(String token, String notebookId, String expected)
            throws Exception {
        JsonNode last = null;
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            last = getGraph(token, notebookId);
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

    private JsonNode reindex(String token, String notebookId) throws Exception {
        MvcResult result = mockMvc.perform(
                        post("/api/v1/notebooks/{notebookId}/graph/reindex", notebookId)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isAccepted())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode search(String token, String notebookId, String query) throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/v1/notebooks/{notebookId}/graph/search", notebookId)
                                .param("q", query)
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode neighborhood(String token,
                                  String notebookId,
                                  String entityId,
                                  int depth) throws Exception {
        MvcResult result = mockMvc.perform(
                        get("/api/v1/notebooks/{notebookId}/graph/entities/{entityId}",
                                notebookId, entityId)
                                .param("depth", Integer.toString(depth))
                                .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode ask(String token, String conversationId, String question) throws Exception {
        AskQuestionRequest request = new AskQuestionRequest(
                question, ChatMode.GRAPH_RAG, null);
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

    private String uploadAndAwaitReady(String token,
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
        return documentId;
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
