package com.notebookmind.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
 * Parcours chat RAG complet sur MongoDB reel : question asynchrone, citations verifiees,
 * refus explicite, idempotence, isolation, cascade et reprise apres arret.
 *
 * <p>Gemini et Chroma sont remplaces par des doubles deterministes ; l'adaptateur Chroma reel est
 * verifie par {@code ChromaVectorStoreIT}.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAiConfiguration.class)
class ChatFlowIT {

    private static final String PASSWORD = "MotDePasse123";
    private static final String QUESTION = "Que garantit le protocole TCP ?";
    private static final int MAX_ATTEMPTS = 200;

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

    @Autowired
    private ChatRecoveryInitializer recoveryInitializer;

    @BeforeEach
    void cleanDatabase() {
        mongoTemplate.remove(new Query(), User.class);
        mongoTemplate.remove(new Query(), RefreshToken.class);
        mongoTemplate.remove(new Query(), Notebook.class);
        mongoTemplate.remove(new Query(), Document.class);
        mongoTemplate.remove(new Query(), DocumentChunk.class);
        mongoTemplate.remove(new Query(), Conversation.class);
        mongoTemplate.remove(new Query(), ConversationMessage.class);
        mongoTemplate.getDb().getCollection("fs.files").drop();
        mongoTemplate.getDb().getCollection("fs.chunks").drop();
        inMemoryVectorStore().clear();
        deterministicChatModel().reset();
    }

    @Test
    void shouldAnswerAsynchronouslyWithValidatedCitationsAndIdempotentRetry() throws Exception {
        String token = register("chat@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Reseaux");
        String documentId = uploadAndAwaitReady(token, notebookId, "reseau.pdf", TestDocuments.pdf(
                "Le protocole TCP garantit une livraison ordonnee des octets. "
                        + "Il retransmet les segments perdus et controle la congestion.",
                "UDP ne garantit ni ordre ni livraison. "
                        + "Il est adapte au streaming et aux jeux en temps reel."));
        String conversationId = createConversation(token, notebookId, null);

        JsonNode asked = ask(token, conversationId, QUESTION, "RAG", "req-1");
        assertThat(asked.get("replayed").asBoolean()).isFalse();
        assertThat(asked.at("/question/content").asText()).isEqualTo(QUESTION);
        assertThat(asked.at("/question/status").asText()).isEqualTo("COMPLETED");
        assertThat(asked.at("/answer/status").asText()).isEqualTo("PENDING");
        String answerId = asked.at("/answer/id").asText();

        JsonNode answer = awaitMessage(token, conversationId, answerId, "COMPLETED");
        assertThat(answer.get("role").asText()).isEqualTo("ASSISTANT");
        assertThat(answer.get("processing").asBoolean()).isFalse();
        assertThat(answer.get("grounded").asBoolean()).isTrue();
        assertThat(answer.get("content").asText()).contains("[S1]");
        assertThat(answer.get("sources")).hasSize(1);
        assertThat(answer.at("/sources/0/marker").asText()).isEqualTo("[S1]");
        assertThat(answer.at("/sources/0/filename").asText()).isEqualTo("reseau.pdf");
        assertThat(answer.at("/sources/0/documentId").asText()).isEqualTo(documentId);
        assertThat(answer.at("/sources/0/pageStart").asInt()).isBetween(1, 2);
        assertThat(answer.at("/sources/0/excerpt").asText()).isNotBlank();
        assertThat(answer.at("/sources/0/score").asDouble()).isBetween(0.0, 1.0);
        assertThat(answer.get("model").asText()).isEqualTo("gemini-2.5-flash");
        assertThat(answer.get("promptTokens").asInt()).isEqualTo(12);
        assertThat(answer.get("completionTokens").asInt()).isEqualTo(24);

        JsonNode conversation = getConversation(token, notebookId, conversationId);
        assertThat(conversation.get("title").asText()).isEqualTo(QUESTION);
        assertThat(conversation.get("messageCount").asInt()).isEqualTo(2);

        MvcResult replayResult = askExpecting(token, conversationId, QUESTION, "RAG", "req-1")
                .andExpect(status().isOk())
                .andReturn();
        JsonNode replayed = objectMapper.readTree(replayResult.getResponse().getContentAsString());
        assertThat(replayed.get("replayed").asBoolean()).isTrue();
        assertThat(replayed.at("/question/id").asText())
                .isEqualTo(asked.at("/question/id").asText());
        assertThat(replayed.at("/answer/id").asText()).isEqualTo(answerId);
        assertThat(messageRepository.countByConversationId(conversationId)).isEqualTo(2);
        assertThat(getConversation(token, notebookId, conversationId)
                .get("messageCount").asInt()).isEqualTo(2);

        JsonNode messages = listMessages(token, conversationId);
        assertThat(messages.get("totalElements").asLong()).isEqualTo(2);
        assertThat(messages.at("/content/0/role").asText()).isEqualTo("USER");
        assertThat(messages.at("/content/1/role").asText()).isEqualTo("ASSISTANT");
    }

    @Test
    void shouldRefuseExplicitlyWhenNotebookHasNoDocument() throws Exception {
        String token = register("refus@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Vide");
        String conversationId = createConversation(token, notebookId, null);

        JsonNode asked = ask(token, conversationId, "Quelle est la capitale de la France ?",
                "RAG", "req-vide");
        JsonNode answer = awaitMessage(token, conversationId,
                asked.at("/answer/id").asText(), "COMPLETED");

        assertThat(answer.get("grounded").asBoolean()).isFalse();
        assertThat(answer.get("content").asText()).isEqualTo(RagPromptBuilder.NO_ANSWER);
        assertThat(answer.get("sources")).isEmpty();
        assertThat(answer.has("model")).isFalse();
    }

    @Test
    void shouldRetryOnceThenRefuseWhenModelNeverCitesAValidSource() throws Exception {
        String token = register("citation@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Citations");
        uploadAndAwaitReady(token, notebookId, "cours.pdf",
                TestDocuments.pdf("La couche transport assure la fiabilite de bout en bout."));
        String conversationId = createConversation(token, notebookId, null);

        deterministicChatModel().setMode(DeterministicChatModel.Mode.INVENTED_CITATION);
        JsonNode invented = ask(token, conversationId,
                "Quel role joue la couche transport ?", "RAG", "req-inventee");
        JsonNode corrected = awaitMessage(token, conversationId,
                invented.at("/answer/id").asText(), "COMPLETED");
        assertThat(corrected.get("grounded").asBoolean()).isTrue();
        assertThat(corrected.get("content").asText()).contains("[S1]");
        assertThat(corrected.get("content").asText()).doesNotContain("[S99]");
        assertThat(corrected.get("sources")).hasSize(1);

        deterministicChatModel().setMode(DeterministicChatModel.Mode.NO_CITATIONS);
        JsonNode uncited = ask(token, conversationId,
                "Quelle est la fiabilite de bout en bout ?", "RAG", "req-sans-citation");
        JsonNode refused = awaitMessage(token, conversationId,
                uncited.at("/answer/id").asText(), "COMPLETED");
        assertThat(refused.get("grounded").asBoolean()).isFalse();
        assertThat(refused.get("content").asText()).isEqualTo(RagPromptBuilder.NO_ANSWER);
        assertThat(refused.get("sources")).isEmpty();
    }

    @Test
    void shouldRejectGraphAndHybridModesUntilTheyAreImplemented() throws Exception {
        String token = register("modes@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Modes");
        String conversationId = createConversation(token, notebookId, null);

        askExpecting(token, conversationId, "Question graphe", "GRAPH_RAG", "req-graph")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        askExpecting(token, conversationId, "Question hybride", "HYBRID", "req-hybrid")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        assertThat(messageRepository.countByConversationId(conversationId)).isZero();
        assertThat(getConversation(token, notebookId, conversationId)
                .get("messageCount").asInt()).isZero();
    }

    @Test
    void shouldIsolateConversationsAndMessagesBetweenAccounts() throws Exception {
        String ownerToken = register("owner-chat@test.local").get("accessToken").asText();
        String otherToken = register("intrus-chat@test.local").get("accessToken").asText();
        String notebookId = createNotebook(ownerToken, "Prive");
        uploadAndAwaitReady(ownerToken, notebookId, "prive.pdf",
                TestDocuments.pdf("Document prive du proprietaire."));
        String conversationId = createConversation(ownerToken, notebookId, "Conversation privee");
        JsonNode asked = ask(ownerToken, conversationId, QUESTION, "RAG", "req-privee");
        awaitMessage(ownerToken, conversationId, asked.at("/answer/id").asText(), "COMPLETED");

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/conversations", notebookId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(post("/api/v1/notebooks/{notebookId}/conversations", notebookId)
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/conversations/{conversationId}",
                        notebookId, conversationId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}/conversations/{conversationId}",
                        notebookId, conversationId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/conversations/{conversationId}/messages", conversationId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONVERSATION_NOT_FOUND"));

        askExpecting(otherToken, conversationId, QUESTION, "RAG", "req-intrus")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONVERSATION_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/conversations/{conversationId}/messages/{messageId}",
                        conversationId, asked.at("/answer/id").asText())
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CONVERSATION_NOT_FOUND"));

        assertThat(messageRepository.countByConversationId(conversationId)).isEqualTo(2);
    }

    @Test
    void shouldCascadeDeleteConversationsAndMessagesWithNotebook() throws Exception {
        String token = register("cascade-chat@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Cascade chat");
        uploadAndAwaitReady(token, notebookId, "cours.pdf",
                TestDocuments.pdf("Contenu utilise par la conversation."));
        String conversationId = createConversation(token, notebookId, null);
        JsonNode asked = ask(token, conversationId, QUESTION, "RAG", "req-cascade");
        awaitMessage(token, conversationId, asked.at("/answer/id").asText(), "COMPLETED");
        assertThat(messageRepository.countByNotebookId(notebookId)).isEqualTo(2);

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(conversationRepository.findById(conversationId)).isEmpty();
        assertThat(messageRepository.countByConversationId(conversationId)).isZero();
        assertThat(messageRepository.countByNotebookId(notebookId)).isZero();
    }

    @Test
    void shouldMarkInterruptedMessagesAsFailedOnRestart() throws Exception {
        String token = register("recovery@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Reprise");
        String conversationId = createConversation(token, notebookId, null);
        Conversation conversation = conversationRepository.findById(conversationId).orElseThrow();

        ConversationMessage orphan = ConversationMessage.assistant(
                conversationId, notebookId, conversation.getOwnerId(),
                ChatMode.RAG, "question-disparue");
        messageRepository.save(orphan);

        recoveryInitializer.run(null);

        ConversationMessage recovered = messageRepository.findById(orphan.getId()).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(MessageStatus.FAILED);
        assertThat(recovered.getErrorCode()).isEqualTo(RagChatProcessor.INTERRUPTED);
        assertThat(recovered.getCompletedAt()).isNotNull();
    }

    private JsonNode ask(String token,
                         String conversationId,
                         String question,
                         String mode,
                         String clientRequestId) throws Exception {
        MvcResult result = askExpecting(token, conversationId, question, mode, clientRequestId)
                .andExpect(status().isAccepted())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private org.springframework.test.web.servlet.ResultActions askExpecting(
            String token,
            String conversationId,
            String question,
            String mode,
            String clientRequestId) throws Exception {
        AskQuestionRequest request = new AskQuestionRequest(
                question, ChatMode.valueOf(mode), clientRequestId);
        return mockMvc.perform(post("/api/v1/conversations/{conversationId}/messages",
                        conversationId)
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)));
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

    private JsonNode getConversation(String token, String notebookId, String conversationId)
            throws Exception {
        MvcResult result = mockMvc.perform(get(
                        "/api/v1/notebooks/{notebookId}/conversations/{conversationId}",
                        notebookId, conversationId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode listMessages(String token, String conversationId) throws Exception {
        MvcResult result = mockMvc.perform(get(
                        "/api/v1/conversations/{conversationId}/messages", conversationId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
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

    private String createConversation(String token, String notebookId, String title)
            throws Exception {
        String body = title == null ? "{}"
                : objectMapper.writeValueAsString(Map.of("title", title));
        MvcResult result = mockMvc.perform(post(
                        "/api/v1/notebooks/{notebookId}/conversations", notebookId)
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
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

    private InMemoryVectorStore inMemoryVectorStore() {
        return (InMemoryVectorStore) vectorStore;
    }

    private DeterministicChatModel deterministicChatModel() {
        return (DeterministicChatModel) chatModel;
    }
}
