package com.notebookmind.notebook;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.security.auth.RefreshToken;
import com.notebookmind.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours complet des notebooks sur MongoDB reel : CRUD, isolation entre comptes et quota
 * documentaire atomique.
 *
 * <p>Execute par maven-failsafe-plugin lors de {@code mvn verify}. Necessite MongoDB local.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotebookFlowIT {

    private static final String PASSWORD = "MotDePasse123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private NotebookRepository notebookRepository;

    @Autowired
    private NotebookService notebookService;

    @BeforeEach
    void cleanDatabase() {
        mongoTemplate.remove(new Query(), User.class);
        mongoTemplate.remove(new Query(), RefreshToken.class);
        mongoTemplate.remove(new Query(), Notebook.class);
    }

    @Test
    void shouldCreateListUpdateAndDeleteNotebook() throws Exception {
        String accessToken = register("crud@test.local").get("accessToken").asText();

        MvcResult creation = mockMvc.perform(post("/api/v1/notebooks")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "  Mes cours  ", "description", "  "))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.title").value("Mes cours"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.documentCount").value(0))
                .andExpect(jsonPath("$.documentLimit").value(4))
                .andExpect(jsonPath("$.graphStatus").value("NOT_INDEXED"))
                .andReturn();
        String notebookId = objectMapper.readTree(creation.getResponse().getContentAsString())
                .get("id").asText();

        mockMvc.perform(get("/api/v1/notebooks")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(notebookId));

        mockMvc.perform(get("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(notebookId));

        mockMvc.perform(patch("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Physique", "description", "Chapitre 1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Physique"))
                .andExpect(jsonPath("$.description").value("Chapitre 1"));

        mockMvc.perform(get("/api/v1/notebooks/" + notebookId + "/stats")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentCount").value(0))
                .andExpect(jsonPath("$.documentLimit").value(4))
                .andExpect(jsonPath("$.remainingDocuments").value(4));

        mockMvc.perform(delete("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));
    }

    @Test
    void shouldPaginateNotebooks() throws Exception {
        String accessToken = register("pagination@test.local").get("accessToken").asText();
        createNotebook(accessToken, "Notebook A");
        createNotebook(accessToken, "Notebook B");
        createNotebook(accessToken, "Notebook C");

        mockMvc.perform(get("/api/v1/notebooks?page=0&size=2")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void shouldHideNotebooksFromOtherAccounts() throws Exception {
        JsonNode owner = register("alice@test.local");
        String ownerToken = owner.get("accessToken").asText();
        String otherToken = register("bob@test.local").get("accessToken").asText();
        String notebookId = createNotebook(ownerToken, "Prive");

        mockMvc.perform(get("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(patch("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + otherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "Pirate"))))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/notebooks/" + notebookId + "/stats")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/notebooks")
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk());
    }

    @Test
    void shouldValidateNotebookPayloadAndRejectEmptyPatch() throws Exception {
        String accessToken = register("validation@test.local").get("accessToken").asText();

        mockMvc.perform(post("/api/v1/notebooks")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", "   "))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        String notebookId = createNotebook(accessToken, "Valide");

        mockMvc.perform(patch("/api/v1/notebooks/" + notebookId)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void shouldRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/notebooks"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void shouldEnforceFourDocumentLimitAtomically() throws Exception {
        JsonNode registration = register("quota@test.local");
        String accessToken = registration.get("accessToken").asText();
        String userId = registration.get("user").get("id").asText();
        String notebookId = createNotebook(accessToken, "Quota");

        int attempts = 12;
        ExecutorService executor = Executors.newFixedThreadPool(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ErrorCode>> futures = new ArrayList<>();
        for (int index = 0; index < attempts; index++) {
            futures.add(executor.submit(() -> {
                start.await();
                try {
                    notebookService.reserveDocumentSlot(userId, notebookId);
                    return null;
                } catch (AppException exception) {
                    return exception.code();
                }
            }));
        }
        start.countDown();

        int successes = 0;
        int limitReached = 0;
        for (Future<ErrorCode> future : futures) {
            ErrorCode code = future.get(30, TimeUnit.SECONDS);
            if (code == null) {
                successes++;
            } else if (code == ErrorCode.DOCUMENT_LIMIT_REACHED) {
                limitReached++;
            } else {
                fail("Code d'erreur inattendu pendant la reservation : " + code);
            }
        }
        executor.shutdownNow();

        assertThat(successes).isEqualTo(4);
        assertThat(limitReached).isEqualTo(attempts - 4);
        assertThat(notebookRepository.findById(notebookId).orElseThrow().getDocumentCount()).isEqualTo(4);

        notebookService.releaseDocumentSlot(userId, notebookId);
        assertThat(notebookService.reserveDocumentSlot(userId, notebookId).getDocumentCount()).isEqualTo(4);
    }

    private JsonNode register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of(
                                "email", email,
                                "password", PASSWORD,
                                "displayName", "Etudiant Test"))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String createNotebook(String accessToken, String title) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/notebooks")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("title", title))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
