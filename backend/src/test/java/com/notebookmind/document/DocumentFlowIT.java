package com.notebookmind.document;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.gridfs.model.GridFSFile;
import com.notebookmind.document.extract.SupportedDocumentTypes;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.security.auth.RefreshToken;
import com.notebookmind.testsupport.InMemoryVectorStore;
import com.notebookmind.testsupport.TestAiConfiguration;
import com.notebookmind.user.User;
import com.notebookmind.vectorstore.VectorStorePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours documentaire complet sur MongoDB et GridFS reels : upload PDF/DOCX, ingestion
 * asynchrone (extraction, embeddings, index), statuts, doublons, quota, isolation et cascade.
 *
 * <p>Gemini et Chroma sont remplaces par des doubles deterministes ; l'adaptateur Chroma reel
 * est verifie par {@code ChromaVectorStoreIT}.</p>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestAiConfiguration.class)
class DocumentFlowIT {

    private static final String PASSWORD = "MotDePasse123";
    private static final int MAX_ATTEMPTS = 150;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MongoTemplate mongoTemplate;

    @Autowired
    private GridFsTemplate gridFsTemplate;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Autowired
    private VectorStorePort vectorStore;

    @BeforeEach
    void cleanDatabase() {
        mongoTemplate.remove(new Query(), User.class);
        mongoTemplate.remove(new Query(), RefreshToken.class);
        mongoTemplate.remove(new Query(), Notebook.class);
        mongoTemplate.remove(new Query(), Document.class);
        mongoTemplate.remove(new Query(), DocumentChunk.class);
        mongoTemplate.getDb().getCollection("fs.files").drop();
        mongoTemplate.getDb().getCollection("fs.chunks").drop();
        inMemoryVectorStore().clear();
    }

    @Test
    void shouldUploadPdfExtractPagesChunksAndVectors() throws Exception {
        String token = register("pdf@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Reseaux");

        JsonNode uploaded = uploadAndAwaitTerminal(token, notebookId, "reseau.pdf", TestDocuments.pdf(
                "Le protocole TCP garantit une livraison ordonnee des octets. "
                        + "Il retransmet les segments perdus et controle la congestion.",
                "UDP ne garantit ni ordre ni livraison. "
                        + "Il est adapte au streaming et aux jeux en temps reel."), "READY");

        assertThat(uploaded.get("status").asText()).isEqualTo("READY");
        assertThat(uploaded.get("pageCount").asInt()).isEqualTo(2);
        assertThat(uploaded.get("chunkCount").asInt()).isGreaterThan(0);
        assertThat(uploaded.get("filename").asText()).isEqualTo("reseau.pdf");
        assertThat(uploaded.get("mimeType").asText()).isEqualTo(SupportedDocumentTypes.PDF);
        assertThat(uploaded.get("sha256").asText()).hasSize(64);

        String documentId = uploaded.get("id").asText();
        List<DocumentChunk> chunks = chunkRepository
                .findByNotebookIdAndDocumentIdOrderByChunkIndexAsc(notebookId, documentId);
        assertThat(chunks).hasSize(uploaded.get("chunkCount").asInt());
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.getText()).isNotBlank();
            assertThat(chunk.getTokenCount()).isPositive();
            assertThat(chunk.getContentHash()).hasSize(64);
            assertThat(chunk.getEmbeddingFingerprint()).isNotBlank();
            assertThat(chunk.getPageStart()).isNotNull().isBetween(1, 2);
            assertThat(chunk.getPageEnd()).isNotNull().isBetween(1, 2);
            assertThat(chunk.getPageStart()).isLessThanOrEqualTo(chunk.getPageEnd());
        });
        assertThat(inMemoryVectorStore().count(
                notebookChromaCollection(notebookId))).isEqualTo(chunks.size());

        GridFSFile storedFile = gridFsTemplate.findOne(
                Query.query(Criteria.where("metadata.documentId").is(documentId)));
        assertThat(storedFile).isNotNull();
        assertThat(storedFile.getMetadata().getString("notebookId")).isEqualTo(notebookId);

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(documentId))
                .andExpect(jsonPath("$[0].status").value("READY"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents/{documentId}/status",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.processing").value(false))
                .andExpect(jsonPath("$.pageCount").value(2));

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("DOCUMENT_NOT_FOUND"));

        assertThat(chunkRepository.countByNotebookIdAndDocumentId(notebookId, documentId)).isZero();
        assertThat(gridFsTemplate.findOne(
                Query.query(Criteria.where("metadata.documentId").is(documentId)))).isNull();
        assertThat(inMemoryVectorStore().totalCount()).isZero();

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/stats", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentCount").value(0))
                .andExpect(jsonPath("$.remainingDocuments").value(4));
    }

    @Test
    void shouldUploadDocxWithoutInventingPageNumbers() throws Exception {
        String token = register("docx@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Word");

        JsonNode uploaded = uploadAndAwaitTerminal(token, notebookId, "cours.docx",
                TestDocuments.docx(
                        "Le modele OSI comporte sept couches.",
                        "La couche transport assure la fiabilite de bout en bout."), "READY");

        assertThat(uploaded.get("status").asText()).isEqualTo("READY");
        assertThat(uploaded.get("pageCount").asInt()).isZero();
        assertThat(uploaded.get("mimeType").asText()).isEqualTo(SupportedDocumentTypes.DOCX);

        List<DocumentChunk> chunks = chunkRepository.findByNotebookIdAndDocumentIdOrderByChunkIndexAsc(
                notebookId, uploaded.get("id").asText());
        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.getPageStart()).isNull();
            assertThat(chunk.getPageEnd()).isNull();
            assertThat(chunk.getText()).isNotBlank();
            assertThat(chunk.getEmbeddingFingerprint()).isNotBlank();
        });
    }

    @Test
    void shouldStoreFailedDocumentForReindexWithoutLosingQuota() throws Exception {
        String token = register("corrupt@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Corrompu");

        byte[] corruptedPdf = "%PDF-1.7\nthis is not a valid pdf body".getBytes(StandardCharsets.US_ASCII);
        JsonNode uploaded = uploadAndAwaitTerminal(token, notebookId, "corrompu.pdf", corruptedPdf, "FAILED");

        assertThat(uploaded.get("errorCode").asText()).isEqualTo("DOCUMENT_EXTRACTION_FAILED");
        assertThat(uploaded.get("chunkCount").asInt()).isZero();
        String documentId = uploaded.get("id").asText();

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/stats", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentCount").value(1));

        mockMvc.perform(post("/api/v1/notebooks/{notebookId}/documents/{documentId}/reindex",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        JsonNode retried = awaitStatus(token, notebookId, documentId, "FAILED");
        assertThat(retried.get("errorCode").asText()).isEqualTo("DOCUMENT_EXTRACTION_FAILED");

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/stats", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentCount").value(0));
    }

    @Test
    void shouldRejectDuplicateAndEnforceFourDocumentLimit() throws Exception {
        String token = register("quota@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Quota");
        byte[] firstPdf = TestDocuments.pdf("Premier document sur les reseaux.");
        uploadAndAwaitTerminal(token, notebookId, "un.pdf", firstPdf, "READY");

        mockMvc.perform(multipart("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .file(new MockMultipartFile("file", "copie.pdf", "application/pdf", firstPdf))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"));

        uploadAndAwaitTerminal(token, notebookId, "deux.pdf",
                TestDocuments.pdf("Deuxieme document sur le transport."), "READY");
        uploadAndAwaitTerminal(token, notebookId, "trois.pdf",
                TestDocuments.pdf("Troisieme document sur le graphe."), "READY");
        uploadAndAwaitTerminal(token, notebookId, "quatre.pdf",
                TestDocuments.pdf("Quatrieme document sur les citations."), "READY");

        mockMvc.perform(multipart("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .file(new MockMultipartFile("file", "cinq.pdf", "application/pdf",
                                TestDocuments.pdf("Cinquieme document refuse par le quota.")))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DOCUMENT_LIMIT_REACHED"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/stats", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentCount").value(4))
                .andExpect(jsonPath("$.remainingDocuments").value(0));

        List<Document> documents = documentRepository
                .findByNotebookIdAndOwnerIdOrderByCreatedAtAsc(notebookId, userId(token));
        String documentToDelete = documents.get(0).getId();
        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentToDelete)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        uploadAndAwaitTerminal(token, notebookId, "cinq.pdf",
                TestDocuments.pdf("Cinquieme document accepte apres suppression."), "READY");

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/stats", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documentCount").value(4));
    }

    @Test
    void shouldIsolateDocumentsBetweenAccounts() throws Exception {
        JsonNode owner = register("owner@test.local");
        String ownerToken = owner.get("accessToken").asText();
        String otherToken = register("intrus@test.local").get("accessToken").asText();
        String notebookId = createNotebook(ownerToken, "Prive");
        JsonNode uploaded = uploadAndAwaitTerminal(ownerToken, notebookId, "prive.pdf",
                TestDocuments.pdf("Document prive du proprietaire."), "READY");
        String documentId = uploaded.get("id").asText();

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTEBOOK_NOT_FOUND"));

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/notebooks/{notebookId}/documents/{documentId}/reindex",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        mockMvc.perform(multipart("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .file(new MockMultipartFile("file", "intrus.pdf", "application/pdf",
                                TestDocuments.pdf("Tentative d'intrusion.")))
                        .header("Authorization", "Bearer " + otherToken))
                .andExpect(status().isNotFound());

        assertThat(documentRepository.findById(documentId)).isPresent();
        assertThat(chunkRepository.countByNotebookIdAndDocumentId(notebookId, documentId)).isPositive();
    }

    @Test
    void shouldCascadeDeleteDocumentsWhenNotebookIsDeleted() throws Exception {
        String token = register("cascade@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Cascade");
        JsonNode first = uploadAndAwaitTerminal(token, notebookId, "un.pdf",
                TestDocuments.pdf("Premier document."), "READY");
        JsonNode second = uploadAndAwaitTerminal(token, notebookId, "deux.docx",
                TestDocuments.docx("Deuxieme document au format Word."), "READY");
        assertThat(inMemoryVectorStore().totalCount()).isPositive();

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(documentRepository.findById(first.get("id").asText())).isEmpty();
        assertThat(documentRepository.findById(second.get("id").asText())).isEmpty();
        assertThat(chunkRepository.countByNotebookIdAndDocumentId(
                notebookId, first.get("id").asText())).isZero();
        assertThat(gridFsTemplate.findOne(Query.query(
                Criteria.where("metadata.notebookId").is(notebookId)))).isNull();
        assertThat(inMemoryVectorStore().totalCount()).isZero();
    }

    @Test
    void shouldRejectUnsupportedContentAndRequireAuthentication() throws Exception {
        String token = register("format@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Formats");

        mockMvc.perform(multipart("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .file(new MockMultipartFile("file", "note.pdf", "application/pdf",
                                "du texte brut, pas un PDF".getBytes(StandardCharsets.UTF_8)))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents", notebookId))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    private JsonNode uploadAndAwaitTerminal(String token,
                                            String notebookId,
                                            String filename,
                                            byte[] content,
                                            String expectedStatus) throws Exception {
        JsonNode created = upload(token, notebookId, filename, content);
        String documentId = created.get("id").asText();
        awaitStatus(token, notebookId, documentId, expectedStatus);
        MvcResult result = mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode awaitStatus(String token,
                                 String notebookId,
                                 String documentId,
                                 String expectedStatus) throws Exception {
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
            if (expectedStatus.equals(status)) {
                return last;
            }
            if ("READY".equals(expectedStatus) && "FAILED".equals(status)) {
                throw new AssertionError("Ingestion en echec : "
                        + last.path("errorCode").asText() + " - "
                        + last.path("errorMessage").asText());
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Statut " + expectedStatus + " non atteint. Dernier statut : "
                + (last == null ? "aucun" : last.get("status").asText()));
    }

    private String notebookChromaCollection(String notebookId) {
        return mongoTemplate.findById(notebookId, Notebook.class).getChromaCollection();
    }

    private InMemoryVectorStore inMemoryVectorStore() {
        return (InMemoryVectorStore) vectorStore;
    }

    private JsonNode upload(String token, String notebookId, String filename, byte[] content) throws Exception {
        MvcResult result = mockMvc.perform(multipart("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .file(new MockMultipartFile("file", filename, MediaType.APPLICATION_OCTET_STREAM_VALUE, content))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString());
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

    private static String userId(String accessToken) {
        String payload = accessToken.split("\\.")[1];
        String json = new String(java.util.Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8);
        int start = json.indexOf("\"sub\":\"") + 7;
        int end = json.indexOf('"', start);
        return json.substring(start, end);
    }
}
