package com.notebookmind.document.upload;

/**
 * Fichier valide pret a etre stocke.
 *
 * @param content  contenu binaire (15 Mo maximum)
 * @param filename nom de fichier nettoye
 * @param mimeType type detecte par Tika
 * @param sha256   empreinte du contenu
 */
public record ValidatedUpload(byte[] content, String filename, String mimeType, String sha256) {
}
