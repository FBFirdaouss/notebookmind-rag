package com.notebookmind.document.chunk;

/**
 * Estimation deterministe du nombre de tokens.
 *
 * <p>Gemini utilise un tokenizer SentencePiece non expose par l'API Java. Pour le decoupage,
 * une approximation a 4 caracteres par token suffit : elle est stable, testable et n'influence
 * que la taille des chunks, jamais les citations. Le modele reel reste la source de verite pour
 * le cout des embeddings.</p>
 */
public final class TokenEstimator {

    private static final int CHARS_PER_TOKEN = 4;

    private TokenEstimator() {
    }

    public static int estimate(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int characters = text.codePointCount(0, text.length());
        return Math.max(1, (characters + CHARS_PER_TOKEN - 1) / CHARS_PER_TOKEN);
    }
}
