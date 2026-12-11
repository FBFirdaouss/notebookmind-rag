package com.notebookmind.document.extract;

import com.notebookmind.common.util.TextNormalizer;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Extraction DOCX avec Apache POI.
 *
 * <p>Les paragraphes et tableaux sont lus dans l'ordre du corps du document. Un DOCX n'a pas de
 * pagination fiable : l'unique page retournee porte {@code pageNumber = null}.</p>
 */
@Component
public class DocxDocumentExtractor implements DocumentTextExtractor {

    @Override
    public boolean supports(String mimeType) {
        return SupportedDocumentTypes.DOCX.equals(mimeType);
    }

    @Override
    public ExtractedDocument extract(byte[] content, String mimeType) {
        try (XWPFDocument docx = new XWPFDocument(new ByteArrayInputStream(content))) {
            List<String> blocks = new ArrayList<>();
            for (IBodyElement element : docx.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    addIfNotBlank(blocks, paragraph.getText());
                } else if (element instanceof XWPFTable table) {
                    addTable(blocks, table);
                }
            }
            String text = TextNormalizer.cleanExtractedText(String.join("\n\n", blocks));
            return new ExtractedDocument(
                    SupportedDocumentTypes.DOCX,
                    0,
                    List.of(new ExtractedPage(null, text)));
        } catch (IOException | RuntimeException exception) {
            throw new DocumentExtractionException(
                    "Le fichier DOCX est illisible ou endommage.", exception);
        }
    }

    private static void addTable(List<String> blocks, XWPFTable table) {
        for (XWPFTableRow row : table.getRows()) {
            String line = row.getTableCells().stream()
                    .map(XWPFTableCell::getText)
                    .map(TextNormalizer::toSingleLine)
                    .filter(cell -> !cell.isBlank())
                    .collect(Collectors.joining(" | "));
            addIfNotBlank(blocks, line);
        }
    }

    private static void addIfNotBlank(List<String> blocks, String text) {
        if (text != null && !text.isBlank()) {
            blocks.add(text.strip());
        }
    }
}
