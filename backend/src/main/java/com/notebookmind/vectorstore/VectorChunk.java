package com.notebookmind.vectorstore;

import java.util.Map;

/**
 * Chunk pret a etre insere dans l'index vectoriel.
 *
 * @param id        identifiant stable (identifiant MongoDB du chunk)
 * @param embedding vecteur du chunk
 * @param text      texte original, restitue par la recherche
 * @param metadata  metadonnees filtrables (documentId, page, empreinte...)
 */
public record VectorChunk(String id, float[] embedding, String text, Map<String, Object> metadata) {
}
