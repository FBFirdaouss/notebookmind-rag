package com.notebookmind.document.extract;

import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Selection de l'extracteur adapte au type MIME detecte.
 */
@Service
public class DocumentExtractionService {

    private final List<DocumentTextExtractor> extractors;

    public DocumentExtractionService(List<DocumentTextExtractor> extractors) {
        this.extractors = List.copyOf(extractors);
    }

    public ExtractedDocument extract(byte[] content, String mimeType) {
        return extractors.stream()
                .filter(extractor -> extractor.supports(mimeType))
                .findFirst()
                .orElseThrow(() -> new DocumentExtractionException(
                        "Aucun extracteur n'est disponible pour le type " + mimeType + "."))
                .extract(content, mimeType);
    }
}
