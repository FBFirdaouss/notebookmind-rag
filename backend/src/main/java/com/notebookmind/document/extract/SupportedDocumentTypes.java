package com.notebookmind.document.extract;

/**
 * Types de documents acceptes a l'import.
 *
 * <p>Le type est determine par Tika a partir du contenu (magic bytes), jamais uniquement par
 * l'extension du fichier.</p>
 */
public final class SupportedDocumentTypes {

    public static final String PDF = "application/pdf";
    public static final String DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private SupportedDocumentTypes() {
    }

    public static boolean isSupported(String mimeType) {
        return PDF.equals(mimeType) || DOCX.equals(mimeType);
    }

    public static String label(String mimeType) {
        if (PDF.equals(mimeType)) {
            return "PDF";
        }
        if (DOCX.equals(mimeType)) {
            return "DOCX";
        }
        return mimeType;
    }
}
