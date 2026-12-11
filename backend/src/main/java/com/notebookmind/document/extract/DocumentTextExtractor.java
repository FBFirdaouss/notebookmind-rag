package com.notebookmind.document.extract;

/**
 * Extracteur specialise par type de document.
 */
public interface DocumentTextExtractor {

    boolean supports(String mimeType);

    /**
     * @throws DocumentExtractionException si le contenu ne peut pas etre lu
     */
    ExtractedDocument extract(byte[] content, String mimeType);
}
