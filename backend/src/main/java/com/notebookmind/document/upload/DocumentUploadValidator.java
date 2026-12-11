package com.notebookmind.document.upload;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.util.Hashing;
import com.notebookmind.document.extract.SupportedDocumentTypes;
import org.apache.tika.Tika;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * Validation d'un upload : taille, contenu non vide, type reel via Tika, empreinte SHA-256.
 *
 * <p>L'extension du fichier n'est jamais utilisee pour accepter un document : un fichier
 * {@code .pdf} qui contient du texte brut est rejete en 415.</p>
 */
@Component
public class DocumentUploadValidator {

    private static final int MAX_FILENAME_LENGTH = 255;
    private static final String DEFAULT_FILENAME = "document";

    private final Tika tika = new Tika();
    private final long maxFileSizeBytes;

    public DocumentUploadValidator(AppProperties properties) {
        this.maxFileSizeBytes = properties.ingestion().maxFileSizeBytes();
    }

    public ValidatedUpload validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Le fichier est vide.");
        }
        if (file.getSize() > maxFileSizeBytes) {
            throw new AppException(
                    ErrorCode.FILE_TOO_LARGE,
                    "Le fichier depasse la taille maximale de " + (maxFileSizeBytes / (1024 * 1024)) + " Mo.");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new AppException(ErrorCode.INTERNAL_ERROR, "Lecture du fichier uploade impossible.");
        }
        if (content.length == 0) {
            throw new AppException(ErrorCode.VALIDATION_FAILED, "Le fichier est vide.");
        }

        String filename = sanitizeFilename(file.getOriginalFilename());
        String mimeType = tika.detect(content, filename);
        if (!SupportedDocumentTypes.isSupported(mimeType)) {
            throw new AppException(
                    ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                    "Format non supporte. Importez un PDF ou un DOCX (type detecte : " + mimeType + ").");
        }
        return new ValidatedUpload(content, filename, mimeType, Hashing.sha256(content));
    }

    private static String sanitizeFilename(String originalFilename) {
        String filename = originalFilename == null ? DEFAULT_FILENAME : originalFilename;
        filename = filename.replace('\\', '/');
        int lastSlash = filename.lastIndexOf('/');
        if (lastSlash >= 0) {
            filename = filename.substring(lastSlash + 1);
        }
        filename = filename.strip();
        if (filename.isBlank() || ".".equals(filename) || "..".equals(filename)) {
            filename = DEFAULT_FILENAME;
        }
        if (filename.length() > MAX_FILENAME_LENGTH) {
            filename = filename.substring(0, MAX_FILENAME_LENGTH);
        }
        return filename;
    }
}
