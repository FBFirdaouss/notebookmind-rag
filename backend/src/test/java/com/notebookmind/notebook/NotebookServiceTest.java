package com.notebookmind.notebook;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.error.NotFoundException;
import com.notebookmind.notebook.dto.CreateNotebookRequest;
import com.notebookmind.notebook.dto.UpdateNotebookRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NotebookServiceTest {

    private static final String OWNER = "owner-1";
    private static final String NOTEBOOK_ID = "665f1c2ab5f4c12a3d4e5f60";
    private static final Instant NOW = Instant.parse("2026-01-01T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private NotebookRepository notebookRepository;
    private MongoTemplate mongoTemplate;
    private NotebookService notebookService;

    @BeforeEach
    void setUp() {
        notebookRepository = mock(NotebookRepository.class);
        mongoTemplate = mock(MongoTemplate.class);
        notebookService = new NotebookService(
                notebookRepository, mongoTemplate, appProperties(), CLOCK, List.of());
    }

    @Test
    void shouldCreateNotebookWithQuotaMetadata() {
        when(notebookRepository.save(any(Notebook.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Notebook notebook = notebookService.create(OWNER, new CreateNotebookRequest("  Mes cours  ", "  "));

        assertThat(notebook.getId()).isNotBlank();
        assertThat(notebook.getOwnerId()).isEqualTo(OWNER);
        assertThat(notebook.getTitle()).isEqualTo("Mes cours");
        assertThat(notebook.getDescription()).isNull();
        assertThat(notebook.getDocumentCount()).isZero();
        assertThat(notebook.getChromaCollection()).isEqualTo("nb_" + notebook.getId());
        assertThat(notebook.getGraphStatus()).isEqualTo(GraphStatus.NOT_INDEXED);
    }

    @Test
    void shouldTreatForeignNotebookAsNotFound() {
        when(notebookRepository.findByIdAndOwnerId("notebook-x", OWNER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notebookService.requireOwned(OWNER, "notebook-x"))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.NOTEBOOK_NOT_FOUND));
    }

    @Test
    void shouldUpdateOwnedNotebook() {
        Notebook notebook = notebook(NOTEBOOK_ID);
        when(notebookRepository.findByIdAndOwnerId(NOTEBOOK_ID, OWNER)).thenReturn(Optional.of(notebook));
        when(notebookRepository.save(notebook)).thenReturn(notebook);

        Notebook updated = notebookService.update(OWNER, NOTEBOOK_ID,
                new UpdateNotebookRequest("Nouveau titre", "Nouvelle description"));

        assertThat(updated.getTitle()).isEqualTo("Nouveau titre");
        assertThat(updated.getDescription()).isEqualTo("Nouvelle description");
        verify(notebookRepository).save(notebook);
    }

    @Test
    void shouldRejectEmptyPatch() {
        assertThatThrownBy(() -> notebookService.update(OWNER, NOTEBOOK_ID,
                new UpdateNotebookRequest(null, null)))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        verify(notebookRepository, never()).save(any(Notebook.class));
    }

    @Test
    void shouldReserveDocumentSlot() {
        Notebook notebook = notebook(NOTEBOOK_ID);
        when(notebookRepository.findByIdAndOwnerId(NOTEBOOK_ID, OWNER)).thenReturn(Optional.of(notebook));
        when(mongoTemplate.findAndModify(
                any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Notebook.class)))
                .thenReturn(notebook);

        Notebook reserved = notebookService.reserveDocumentSlot(OWNER, NOTEBOOK_ID);

        assertThat(reserved).isSameAs(notebook);
    }

    @Test
    void shouldRejectReservationWhenQuotaIsReached() {
        when(notebookRepository.findByIdAndOwnerId(NOTEBOOK_ID, OWNER))
                .thenReturn(Optional.of(notebook(NOTEBOOK_ID)));
        when(mongoTemplate.findAndModify(
                any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Notebook.class)))
                .thenReturn(null);
        when(notebookRepository.existsById(NOTEBOOK_ID)).thenReturn(true);

        assertThatThrownBy(() -> notebookService.reserveDocumentSlot(OWNER, NOTEBOOK_ID))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.DOCUMENT_LIMIT_REACHED));
    }

    @Test
    void shouldReturnNotFoundWhenNotebookDisappearsDuringReservation() {
        when(notebookRepository.findByIdAndOwnerId(NOTEBOOK_ID, OWNER))
                .thenReturn(Optional.of(notebook(NOTEBOOK_ID)));
        when(mongoTemplate.findAndModify(
                any(Query.class), any(Update.class), any(FindAndModifyOptions.class), eq(Notebook.class)))
                .thenReturn(null);
        when(notebookRepository.existsById(NOTEBOOK_ID)).thenReturn(false);

        assertThatThrownBy(() -> notebookService.reserveDocumentSlot(OWNER, NOTEBOOK_ID))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.NOTEBOOK_NOT_FOUND));
    }

    @Test
    void shouldReleaseDocumentSlotIdempotently() {
        notebookService.releaseDocumentSlot(OWNER, NOTEBOOK_ID);

        verify(mongoTemplate).updateFirst(any(Query.class), any(Update.class), eq(Notebook.class));
    }

    @Test
    void shouldExposeRemainingDocumentSlotsInStats() {
        Notebook notebook = notebook(NOTEBOOK_ID);
        ReflectionTestUtils.setField(notebook, "documentCount", 3);
        when(notebookRepository.findByIdAndOwnerId(NOTEBOOK_ID, OWNER)).thenReturn(Optional.of(notebook));

        NotebookStatsResponse stats = notebookService.stats(OWNER, NOTEBOOK_ID);

        assertThat(stats.documentCount()).isEqualTo(3);
        assertThat(stats.documentLimit()).isEqualTo(4);
        assertThat(stats.remainingDocuments()).isEqualTo(1);
    }

    private static Notebook notebook(String id) {
        Notebook notebook = new Notebook(OWNER, "Titre", "Description");
        ReflectionTestUtils.setField(notebook, "id", id);
        ReflectionTestUtils.setField(notebook, "chromaCollection", "nb_" + id);
        return notebook;
    }

    private static AppProperties appProperties() {
        return new AppProperties(
                new AppProperties.Cors(List.of("http://localhost:5173")),
                new AppProperties.Ai(
                        "gemini",
                        "",
                        new AppProperties.Chat("gemini-2.5-flash", 0.2, 2048, java.time.Duration.ofSeconds(90)),
                        new AppProperties.Embedding("gemini-embedding-001", 768, "RETRIEVAL_DOCUMENT", 32)),
                new AppProperties.VectorStore(
                        "http://localhost:8000", java.time.Duration.ofSeconds(5),
                        "default_tenant", "default_database"),
                new AppProperties.Ingestion(15_728_640, 4, 700, 120, 2, 32),
                new AppProperties.Rag(20, 0.35, 12, 6000, 60, 0.8, 4),
                new AppProperties.Graph(true, 2, 40, 80, 12, 15, 4, 12000, true));
    }
}
