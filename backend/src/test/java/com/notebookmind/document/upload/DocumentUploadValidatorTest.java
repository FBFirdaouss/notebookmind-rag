package com.notebookmind.document.upload;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.document.TestDocuments;
import com.notebookmind.document.extract.SupportedDocumentTypes;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentUploadValidatorTest {

    private static final long MAX_SIZE = 1_048_576;

    private final DocumentUploadValidator validator = new DocumentUploadValidator(properties(MAX_SIZE));

    @Test
    void shouldAcceptPdfDetectedByContent() {
        ValidatedUpload upload = validator.validate(new MockMultipartFile(
                "file", "..\\cours.pdf", "application/octet-stream", TestDocuments.pdf("Contenu PDF valide.")));

        assertThat(upload.mimeType()).isEqualTo(SupportedDocumentTypes.PDF);
        assertThat(upload.filename()).isEqualTo("cours.pdf");
        assertThat(upload.sha256()).hasSize(64);
    }

    @Test
    void shouldAcceptDocxDetectedByContent() {
        ValidatedUpload upload = validator.validate(new MockMultipartFile(
                "file", "cours.docx", "application/octet-stream",
                TestDocuments.docx("Un paragraphe de cours.")));

        assertThat(upload.mimeType()).isEqualTo(SupportedDocumentTypes.DOCX);
    }

    @Test
    void shouldRejectFileWhoseContentDoesNotMatchExtension() {
        assertThatThrownBy(() -> validator.validate(new MockMultipartFile(
                "file", "faux.pdf", "application/pdf", "ceci est du texte brut".getBytes())))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void shouldRejectEmptyFile() {
        assertThatThrownBy(() -> validator.validate(new MockMultipartFile(
                "file", "vide.pdf", "application/pdf", new byte[0])))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void shouldRejectOversizedFileBeforeDetection() {
        assertThatThrownBy(() -> validator.validate(new MockMultipartFile(
                "file", "gros.pdf", "application/pdf", new byte[(int) MAX_SIZE + 1])))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.code()).isEqualTo(ErrorCode.FILE_TOO_LARGE));
    }

    @Test
    void shouldFallbackToDefaultFilename() {
        ValidatedUpload upload = validator.validate(new MockMultipartFile(
                "file", "   ", "application/pdf", TestDocuments.pdf("Contenu.")));

        assertThat(upload.filename()).isEqualTo("document");
    }

    private static AppProperties properties(long maxFileSizeBytes) {
        return new AppProperties(
                new AppProperties.Cors(List.of("http://localhost:5173")),
                new AppProperties.Ai(
                        "gemini",
                        "",
                        new AppProperties.Chat("gemini-2.5-flash", 0.2, 2048, Duration.ofSeconds(90)),
                        new AppProperties.Embedding("gemini-embedding-001", 768, "RETRIEVAL_DOCUMENT", 32)),
                new AppProperties.VectorStore(
                        "http://localhost:8000", Duration.ofSeconds(5),
                        "default_tenant", "default_database"),
                new AppProperties.Ingestion(maxFileSizeBytes, 4, 700, 120, 2, 32),
                new AppProperties.Rag(20, 0.35, 12, 6000, 60, 0.8, 4),
                new AppProperties.Graph(true, 2, 40, 80, 12, 15, 4, 12000, true));
    }
}
