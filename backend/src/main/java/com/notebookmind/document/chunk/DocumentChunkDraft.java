package com.notebookmind.document.chunk;

/**
 * Chunk pret a etre persiste.
 */
public record DocumentChunkDraft(
        int chunkIndex,
        String text,
        Integer pageStart,
        Integer pageEnd,
        int charStart,
        int charEnd,
        int tokenCount,
        String contentHash
) {
}
