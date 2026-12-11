package com.notebookmind.document;

import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.document.extract.SupportedDocumentTypes;
import com.notebookmind.document.upload.DocumentUploadValidator;
import com.notebookmind.document.upload.GridFsDocumentStorage;
import com.notebookmind.document.upload.ValidatedUpload;
import com.notebookmind.notebook.Notebook;
import com.notebookmind.notebook.NotebookService;
import com.notebookmind.vectorstore.VectorStorePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DocumentServiceTest {

    private static final String OWNER = "owner-1";
    private static final String NOTEBOOK = "notebook-1";
    private static final String DOCUMENT = "document-1";
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private DocumentRepository documentRepository;
    private DocumentChunkRepository chunkRepository;
    private NotebookService notebookService;
    private GridFsDocumentStorage storage;
    private DocumentUploadValidator uploadValidator;
    private DocumentIngestionDispatcher dispatcher;
    private VectorStorePort vectorStore;
    private MongoTemplate mongoTemplate;
    private ApplicationEventPublisher eventPublisher;
    private DocumentService documentService;
    private Notebook notebook;

    @BeforeEach
    void setUp() {
        documentRepository = mock(DocumentRepository.class);
        chunkRepository = mock(DocumentChunkRepository.class);
        notebookService = mock(NotebookService.class);
        storage = mock(GridFsDocumentStorage.class);
        uploadValidator = mock(DocumentUploadValidator.class);
        dispatcher = mock(DocumentIngestionDispatcher.class);
        vectorStore = mock(VectorStorePort.class);
        mongoTemplate = mock(MongoTemplate.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        notebook = new Notebook(OWNER, "Cours", null);
        when(notebookService.requireOwned(OWNER, NOTEBOOK)).thenReturn(notebook);
        documentService = new DocumentService(
                documentRepository, chunkRepository, notebookService, storage,
                uploadValidator, dispatcher, vectorStore, mongoTemplate,
                eventPublisher, CLOCK);
    }

    @Test
    void shouldRejectDuplicateBeforeReservingQuota() {
        when(uploadValidator.validate(any(MultipartFile.class))).thenReturn(
                new ValidatedUpload(new byte[]{1}, "cours.pdf", SupportedDocumentTypes.PDF, "sha-1"));
        when(documentRepository.existsByNotebookIdAndSha256(NOTEBOOK, "sha-1")).thenReturn(true);

        assertThatThrownBy(() -> documentService.upload(OWNER, NOTEBOOK, mock(MultipartFile.class)))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.DUPLICATE_DOCUMENT));

        verify(notebookService, never()).reserveDocumentSlot(anyString(), anyString());
        verify(dispatcher, never()).submit(anyString());
    }

    @Test
    void shouldReleaseQuotaWhenStorageFails() {
        when(uploadValidator.validate(any(MultipartFile.class))).thenReturn(
                new ValidatedUpload(new byte[]{1}, "cours.pdf", SupportedDocumentTypes.PDF, "sha-1"));
        when(documentRepository.existsByNotebookIdAndSha256(NOTEBOOK, "sha-1")).thenReturn(false);
        when(storage.store(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenThrow(new IllegalStateException("GridFS indisponible"));

        assertThatThrownBy(() -> documentService.upload(OWNER, NOTEBOOK, mock(MultipartFile.class)))
                .isInstanceOf(IllegalStateException.class);

        verify(notebookService).releaseDocumentSlot(OWNER, NOTEBOOK);
        verify(documentRepository).deleteById(anyString());
        verify(dispatcher, never()).submit(anyString());
    }

    @Test
    void shouldSubmitAsyncIngestionAfterUpload() {
        when(uploadValidator.validate(any(MultipartFile.class))).thenReturn(
                new ValidatedUpload(new byte[]{1}, "cours.pdf", SupportedDocumentTypes.PDF, "sha-1"));
        when(documentRepository.existsByNotebookIdAndSha256(NOTEBOOK, "sha-1")).thenReturn(false);
        when(storage.store(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn("gridfs-1");
        when(documentRepository.save(any(Document.class))).thenAnswer(invocation -> {
            Document saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", DOCUMENT);
            return saved;
        });

        DocumentResponse response = documentService.upload(OWNER, NOTEBOOK, mock(MultipartFile.class));

        assertThat(response.id()).isEqualTo(DOCUMENT);
        assertThat(response.status()).isEqualTo(DocumentStatus.UPLOADED);
        verify(dispatcher).submit(DOCUMENT);
    }

    @Test
    void shouldDeleteDocumentVectorsAndReleaseSlot() {
        Document document = chunkedDocument();
        when(documentRepository.findByIdAndNotebookIdAndOwnerId(DOCUMENT, NOTEBOOK, OWNER))
                .thenReturn(Optional.of(document));

        documentService.delete(OWNER, NOTEBOOK, DOCUMENT);

        verify(vectorStore).deleteDocument(notebook.getChromaCollection(), DOCUMENT);
        verify(chunkRepository).deleteByNotebookIdAndDocumentId(NOTEBOOK, DOCUMENT);
        verify(storage).delete("gridfs-1");
        verify(documentRepository).delete(document);
        verify(notebookService).releaseDocumentSlot(OWNER, NOTEBOOK);
    }

    @Test
    void shouldRejectDeleteWhileProcessing() {
        Document document = chunkedDocument();
        document.markExtracting(NOW);
        when(documentRepository.findByIdAndNotebookIdAndOwnerId(DOCUMENT, NOTEBOOK, OWNER))
                .thenReturn(Optional.of(document));

        assertThatThrownBy(() -> documentService.delete(OWNER, NOTEBOOK, DOCUMENT))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.DOCUMENT_BUSY));

        verify(vectorStore, never()).deleteDocument(anyString(), anyString());
        verify(storage, never()).delete(anyString());
        verify(notebookService, never()).releaseDocumentSlot(anyString(), anyString());
    }

    @Test
    void shouldRejectReindexWhenAnotherProcessAlreadyClaimed() {
        when(documentRepository.findByIdAndNotebookIdAndOwnerId(DOCUMENT, NOTEBOOK, OWNER))
                .thenReturn(Optional.of(chunkedDocument()));
        when(mongoTemplate.findAndModify(
                any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Document.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> documentService.reindex(OWNER, NOTEBOOK, DOCUMENT))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.DOCUMENT_BUSY));

        verify(dispatcher, never()).submit(anyString());
    }

    @Test
    void shouldReturnNotFoundForDocumentOfAnotherNotebook() {
        when(documentRepository.findByIdAndNotebookIdAndOwnerId("autre", NOTEBOOK, OWNER))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> documentService.get(OWNER, NOTEBOOK, "autre"))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.DOCUMENT_NOT_FOUND));
    }

    private static Document chunkedDocument() {
        Document document = new Document(
                NOTEBOOK, OWNER, "cours.pdf", SupportedDocumentTypes.PDF, 1024, "sha-1");
        ReflectionTestUtils.setField(document, "id", DOCUMENT);
        document.attachStoredFile("gridfs-1");
        document.markChunked(2, 4, NOW);
        return document;
    }
}
