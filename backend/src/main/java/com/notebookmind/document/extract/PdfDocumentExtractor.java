package com.notebookmind.document.extract;

import com.notebookmind.common.util.TextNormalizer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Extraction PDF page par page avec PDFBox.
 *
 * <p>Chaque page est traitee separement afin de conserver un numero de page fiable pour les
 * citations. Un PDF scanne sans couche texte produit des pages vides : le pipeline marquera le
 * document en echec plutot que d'inventer du contenu.</p>
 */
@Component
public class PdfDocumentExtractor implements DocumentTextExtractor {

    @Override
    public boolean supports(String mimeType) {
        return SupportedDocumentTypes.PDF.equals(mimeType);
    }

    @Override
    public ExtractedDocument extract(byte[] content, String mimeType) {
        try (PDDocument pdf = Loader.loadPDF(content)) {
            int pageCount = pdf.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);

            List<ExtractedPage> pages = new ArrayList<>(pageCount);
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = TextNormalizer.cleanExtractedText(stripper.getText(pdf));
                pages.add(new ExtractedPage(page, text));
            }
            return new ExtractedDocument(SupportedDocumentTypes.PDF, pageCount, List.copyOf(pages));
        } catch (InvalidPasswordException exception) {
            throw new DocumentExtractionException(
                    "Le PDF est protege par un mot de passe et ne peut pas etre lu.", exception);
        } catch (IOException exception) {
            throw new DocumentExtractionException(
                    "Le PDF est illisible ou endommage.", exception);
        }
    }
}
