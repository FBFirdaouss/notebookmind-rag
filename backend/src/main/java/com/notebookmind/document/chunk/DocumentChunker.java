package com.notebookmind.document.chunk;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.util.Hashing;
import com.notebookmind.common.util.TextNormalizer;
import com.notebookmind.document.extract.ExtractedDocument;
import com.notebookmind.document.extract.ExtractedPage;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decoupage du texte en chunks avec chevauchement.
 *
 * <p>Algorithme :</p>
 * <ol>
 *   <li>le texte de chaque page est segmente en phrases (ponctuation forte ou paragraphes) ;</li>
 *   <li>les phrases sont accumulees jusqu'a la cible de tokens ;</li>
 *   <li>les dernieres phrases du chunk precedent sont reprises dans le suivant, dans la limite
 *       du chevauchement configure ;</li>
 *   <li>une phrase trop longue est decoupee sur des frontieres de mots.</li>
 * </ol>
 *
 * <p>Les chunks peuvent traverser une frontiere de page ; {@code pageStart}/{@code pageEnd}
 * indiquent alors la plage reelle. Pour un DOCX, les deux valeurs restent nulles.</p>
 */
@Component
public class DocumentChunker {

    private static final Pattern SENTENCE_BOUNDARY = Pattern.compile("(?<=[.!?\u2026])\\s+|\\n{2,}");

    private final int targetTokens;
    private final int overlapTokens;

    public DocumentChunker(AppProperties properties) {
        this.targetTokens = properties.ingestion().chunkSizeTokens();
        this.overlapTokens = properties.ingestion().chunkOverlapTokens();
        if (overlapTokens >= targetTokens) {
            throw new IllegalStateException(
                    "app.ingestion.chunk-overlap-tokens doit etre strictement inferieur a chunk-size-tokens.");
        }
    }

    public List<DocumentChunkDraft> chunk(ExtractedDocument document) {
        List<Sentence> sentences = new ArrayList<>();
        int globalOffset = 0;
        for (ExtractedPage page : document.pages()) {
            String text = page.text();
            if (text != null && !text.isBlank()) {
                segmentPage(text, page.pageNumber(), globalOffset, sentences);
                globalOffset += text.length() + 2;
            }
        }
        if (sentences.isEmpty()) {
            return List.of();
        }

        List<DocumentChunkDraft> drafts = new ArrayList<>();
        int index = 0;
        int chunkIndex = 0;
        while (index < sentences.size()) {
            int end = index;
            int tokens = 0;
            while (end < sentences.size()) {
                int sentenceTokens = sentences.get(end).tokenCount();
                if (tokens > 0 && tokens + sentenceTokens > targetTokens) {
                    break;
                }
                tokens += sentenceTokens;
                end++;
            }

            drafts.add(toDraft(chunkIndex++, sentences.subList(index, end)));

            if (end >= sentences.size()) {
                break;
            }
            int next = end;
            int overlap = 0;
            while (next > index + 1) {
                int candidate = sentences.get(next - 1).tokenCount();
                if (overlap + candidate > overlapTokens) {
                    break;
                }
                next--;
                overlap += candidate;
            }
            index = next;
        }
        return drafts;
    }

    private void segmentPage(String text, Integer pageNumber, int globalOffset, List<Sentence> output) {
        Matcher matcher = SENTENCE_BOUNDARY.matcher(text);
        int start = 0;
        while (matcher.find()) {
            addSegment(text, start, matcher.start(), pageNumber, globalOffset, output);
            start = matcher.end();
        }
        addSegment(text, start, text.length(), pageNumber, globalOffset, output);
    }

    private void addSegment(String text,
                            int rawStart,
                            int rawEnd,
                            Integer pageNumber,
                            int globalOffset,
                            List<Sentence> output) {
        int start = rawStart;
        int end = rawEnd;
        while (start < end && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        if (start >= end) {
            return;
        }

        String segment = text.substring(start, end);
        int tokens = TokenEstimator.estimate(segment);
        if (tokens <= targetTokens) {
            output.add(new Sentence(segment, pageNumber, globalOffset + start, globalOffset + end, tokens));
            return;
        }
        splitLongSegment(text, start, end, pageNumber, globalOffset, output);
    }

    private void splitLongSegment(String text,
                                  int start,
                                  int end,
                                  Integer pageNumber,
                                  int globalOffset,
                                  List<Sentence> output) {
        int cursor = start;
        while (cursor < end) {
            int pieceStart = cursor;
            int pieceTokens = 0;
            int pieceEnd = cursor;
            int index = cursor;

            while (index < end) {
                while (index < end && Character.isWhitespace(text.charAt(index))) {
                    index++;
                }
                if (index >= end) {
                    break;
                }
                int wordStart = index;
                while (index < end && !Character.isWhitespace(text.charAt(index))) {
                    index++;
                }
                int wordTokens = TokenEstimator.estimate(text.substring(wordStart, index));
                if (pieceTokens > 0 && pieceTokens + wordTokens > targetTokens) {
                    break;
                }
                pieceTokens += wordTokens;
                pieceEnd = index;
            }

            if (pieceEnd == pieceStart) {
                pieceEnd = end;
            }
            int trimmedEnd = pieceEnd;
            while (trimmedEnd > pieceStart && Character.isWhitespace(text.charAt(trimmedEnd - 1))) {
                trimmedEnd--;
            }
            if (trimmedEnd > pieceStart) {
                String piece = text.substring(pieceStart, trimmedEnd);
                output.add(new Sentence(piece, pageNumber,
                        globalOffset + pieceStart, globalOffset + trimmedEnd,
                        TokenEstimator.estimate(piece)));
            }
            cursor = pieceEnd;
            while (cursor < end && Character.isWhitespace(text.charAt(cursor))) {
                cursor++;
            }
        }
    }

    private static DocumentChunkDraft toDraft(int chunkIndex, List<Sentence> sentences) {
        StringBuilder text = new StringBuilder();
        for (Sentence sentence : sentences) {
            if (!text.isEmpty()) {
                text.append(' ');
            }
            text.append(TextNormalizer.toSingleLine(sentence.text()));
        }
        String chunkText = text.toString();
        Sentence first = sentences.get(0);
        Sentence last = sentences.get(sentences.size() - 1);
        return new DocumentChunkDraft(
                chunkIndex,
                chunkText,
                first.pageNumber(),
                last.pageNumber(),
                first.charStart(),
                last.charEnd(),
                TokenEstimator.estimate(chunkText),
                Hashing.sha256(chunkText));
    }

    private record Sentence(String text, Integer pageNumber, int charStart, int charEnd, int tokenCount) {
    }
}
