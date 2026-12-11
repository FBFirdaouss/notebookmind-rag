package com.notebookmind.document.upload;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.gridfs.GridFsTemplate;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Stockage des fichiers originaux dans GridFS.
 *
 * <p>Les metadonnees permettent de retrouver un fichier par document et de verifier l'isolation
 * en cas d'audit. GridFS est le seul magasin : aucun chemin local n'est expose ni manipule.</p>
 */
@Component
public class GridFsDocumentStorage {

    private final GridFsTemplate gridFsTemplate;

    public GridFsDocumentStorage(GridFsTemplate gridFsTemplate) {
        this.gridFsTemplate = gridFsTemplate;
    }

    public String store(String documentId,
                        String notebookId,
                        String ownerId,
                        String filename,
                        String contentType,
                        String sha256,
                        byte[] content) {
        Document metadata = new Document()
                .append("documentId", documentId)
                .append("notebookId", notebookId)
                .append("ownerId", ownerId)
                .append("sha256", sha256);
        ObjectId fileId = gridFsTemplate.store(
                new ByteArrayInputStream(content), filename, contentType, metadata);
        return fileId.toHexString();
    }

    public byte[] load(String storedFileId) {
        try (InputStream inputStream = gridFsTemplate.getResource(requireFile(storedFileId)).getInputStream()) {
            return inputStream.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("Lecture du fichier stocke impossible.", exception);
        }
    }

    public void delete(String storedFileId) {
        gridFsTemplate.delete(fileQuery(storedFileId));
    }

    public boolean exists(String storedFileId) {
        return gridFsTemplate.findOne(fileQuery(storedFileId)) != null;
    }

    private com.mongodb.client.gridfs.model.GridFSFile requireFile(String storedFileId) {
        com.mongodb.client.gridfs.model.GridFSFile file = gridFsTemplate.findOne(fileQuery(storedFileId));
        if (file == null) {
            throw new IllegalStateException("Fichier stocke introuvable : " + storedFileId);
        }
        return file;
    }

    private static Query fileQuery(String storedFileId) {
        try {
            return Query.query(Criteria.where("_id").is(new ObjectId(storedFileId)));
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Identifiant de fichier GridFS invalide : " + storedFileId, exception);
        }
    }
}
