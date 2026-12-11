package com.notebookmind.document;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mongodb.client.gridfs.model.GridFSFile;
import com.notebookmind.document.extract.SupportedDocumentTypes;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.security.auth.RefreshToken;
import com.notebookmind.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
 * Parcours documentaire complet sur MongoDB et GridFS reels : upload PDF/DOCX, extraction,
 * chunking, doublons, quota, isolation et suppression en cascade.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DocumentFlowIT {

    private static final String PASSWORD = "MotDePasse123";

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

    @BeforeEach
    void cleanDatabase() {
        mongoTemplate.remove(new Query(), User.class);
        mongoTemplate.remove(new Query(), RefreshToken.class);
        mongoTemplate.remove(new Query(), Notebook.class);
        mongoTemplate.remove(new Query(), Document.class);
        mongoTemplate.remove(new Query(), DocumentChunk.class);
        mongoTemplate.getDb().getCollection("fs.files").drop();
        mongoTemplate.getDb().getCollection("fs.chunks").drop();
    }

    @Test
    void shouldUploadPdfExtractPagesAndChunks() throws Exception {
        String token = register("pdf@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Reseaux");

        JsonNode uploaded = uploadPdf(token, notebookId, "reseau.pdf", TestDocuments.pdf(
                "Le protocole TCP garantit une livraison ordonnee des octets. "
                        + "Il retransmet les segments perdus et controle la congestion.",
                "UDP ne garantit ni ordre ni livraison. "
                        + "Il est adapte au streaming et aux jeux en temps reel."));

        assertThat(uploaded.get("status").asText()).isEqualTo("CHUNKED");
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
            assertThat(chunk.getPageStart()).isNotNull().isBetween(1, 2);
            assertThat(chunk.getPageEnd()).isNotNull().isBetween(1, 2);
            assertThat(chunk.getPageStart()).isLessThanOrEqualTo(chunk.getPageEnd());
        });

        GridFSFile storedFile = gridFsTemplate.findOne(
                Query.query(Criteria.where("metadata.documentId").is(documentId)));
        assertThat(storedFile).isNotNull();
        assertThat(storedFile.getMetadata().getString("notebookId")).isEqualTo(notebookId);

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(documentId));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents/{documentId}",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHUNKED"));

        mockMvc.perform(get("/api/v1/notebooks/{notebookId}/documents/{documentId}/status",
                        notebookId, documentId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CHUNKED"))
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

        JsonNode uploaded = upload(token, notebookId, "cours.docx",
                TestDocuments.docx(
                        "Le modele OSI comporte sept couches.",
                        "La couche transport assure la fiabilite de bout en bout."));

        assertThat(uploaded.get("status").asText()).isEqualTo("CHUNKED");
        assertThat(uploaded.get("pageCount").asInt()).isZero();
        assertThat(uploaded.get("mimeType").asText()).isEqualTo(SupportedDocumentTypes.DOCX);

        List<DocumentChunk> chunks = chunkRepository.findByNotebookIdAndDocumentIdOrderByChunkIndexAsc(
                notebookId, uploaded.get("id").asText());
        assertThat(chunks).isNotEmpty();
        assertThat(chunks).allSatisfy(chunk -> {
            assertThat(chunk.getPageStart()).isNull();
            assertThat(chunk.getPageEnd()).isNull();
            assertThat(chunk.getText()).isNotBlank();
        });
    }

    @Test
    void shouldStoreFailedDocumentForReindexWithoutLosingQuota() throws Exception {
        String token = register("corrupt@test.local").get("accessToken").asText();
        String notebookId = createNotebook(token, "Corrompu");

        byte[] corruptedPdf = "%PDF-1.7\nthis is not a valid pdf body".getBytes(StandardCharsets.US_ASCII);
        JsonNode uploaded = upload(token, notebookId, "corrompu.pdf", corruptedPdf);

        assertThat(uploaded.get("status").asText()).isEqualTo("FAILED");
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
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));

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
        upload(token, notebookId, "un.pdf", firstPdf);

        mockMvc.perform(multipart("/api/v1/notebooks/{notebookId}/documents", notebookId)
                        .file(new MockMultipartFile("file", "copie.pdf", "application/pdf", firstPdf))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_DOCUMENT"));

        upload(token, notebookId, "deux.pdf", TestDocuments.pdf("Deuxieme document sur le transport."));
        upload(token, notebookId, "trois.pdf", TestDocuments.pdf("Troisieme document sur le graphe."));
        upload(token, notebookId, "quatre.pdf", TestDocuments.pdf("Quatrieme document sur les citations."));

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

        upload(token, notebookId, "cinq.pdf", TestDocuments.pdf("Cinquieme document accepte apres suppression."));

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
        JsonNode uploaded = uploadPdf(ownerToken, notebookId, "prive.pdf",
                TestDocuments.pdf("Document prive du proprietaire."));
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
        JsonNode first = uploadPdf(token, notebookId, "un.pdf", TestDocuments.pdf("Premier document."));
        JsonNode second = upload(token, notebookId, "deux.docx",
                TestDocuments.docx("Deuxieme document au format Word."));

        mockMvc.perform(delete("/api/v1/notebooks/{notebookId}", notebookId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(documentRepository.findById(first.get("id").asText())).isEmpty();
        assertThat(documentRepository.findById(second.get("id").asText())).isEmpty();
        assertThat(chunkRepository.countByNotebookIdAndDocumentId(
                notebookId, first.get("id").asText())).isZero();
        assertThat(gridFsTemplate.findOne(Query.query(
                Criteria.where("metadata.notebookId").is(notebookId)))).isNull();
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

    private JsonNode uploadPdf(String token, String notebookId, String filename, byte[] pdf) throws Exception {
        return upload(token, notebookId, filename, pdf);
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
