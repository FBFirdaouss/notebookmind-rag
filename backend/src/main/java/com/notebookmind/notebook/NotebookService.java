package com.notebookmind.notebook;

import com.notebookmind.common.config.AppProperties;
import com.notebookmind.common.error.AppException;
import com.notebookmind.common.error.ConflictException;
import com.notebookmind.common.error.ErrorCode;
import com.notebookmind.common.error.NotFoundException;
import com.notebookmind.notebook.dto.CreateNotebookRequest;
import com.notebookmind.notebook.dto.UpdateNotebookRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.List;
import java.util.Objects;

/**
 * Cycle de vie des notebooks et gestion du quota documentaire.
 *
 * <p>Toutes les operations verifient {@code ownerId} : un notebook appartenant a un autre compte
 * est traite comme inexistant (404), jamais comme interdit (403), afin de ne pas reveler son
 * existence.</p>
 *
 * <p>Le quota de documents est reserve de facon atomique : la condition
 * {@code documentCount < limite} fait partie de l'operation MongoDB, ce qui garantit la limite
 * meme avec des uploads concurrents, sans transaction.</p>
 */
@Service
public class NotebookService {

    private final NotebookRepository notebookRepository;
    private final MongoTemplate mongoTemplate;
    private final Clock clock;
    private final int maxDocumentsPerNotebook;
    private final List<NotebookCleanupHook> cleanupHooks;

    public NotebookService(NotebookRepository notebookRepository,
                           MongoTemplate mongoTemplate,
                           AppProperties appProperties,
                           Clock clock,
                           List<NotebookCleanupHook> cleanupHooks) {
        this.notebookRepository = notebookRepository;
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
        this.maxDocumentsPerNotebook = appProperties.ingestion().maxDocumentsPerNotebook();
        this.cleanupHooks = List.copyOf(cleanupHooks);
    }

    public Notebook create(String ownerId, CreateNotebookRequest request) {
        Notebook notebook = new Notebook(ownerId, request.title(), request.description());
        return notebookRepository.save(notebook);
    }

    public Page<Notebook> list(String ownerId, Pageable pageable) {
        return notebookRepository.findByOwnerId(ownerId, pageable);
    }

    /**
     * Charge un notebook en verifiant qu'il appartient bien a {@code ownerId}.
     *
     * @throws NotFoundException si le notebook n'existe pas ou appartient a un autre compte
     */
    public Notebook requireOwned(String ownerId, String notebookId) {
        Objects.requireNonNull(ownerId, "ownerId");
        Objects.requireNonNull(notebookId, "notebookId");
        return notebookRepository.findByIdAndOwnerId(notebookId, ownerId)
                .orElseThrow(NotebookService::notebookNotFound);
    }

    public Notebook update(String ownerId, String notebookId, UpdateNotebookRequest request) {
        if (request.title() == null && request.description() == null) {
            throw new AppException(
                    ErrorCode.VALIDATION_FAILED,
                    "Aucune modification fournie : renseignez au moins le titre ou la description.");
        }
        Notebook notebook = requireOwned(ownerId, notebookId);
        notebook.applyUpdate(request.title(), request.description());
        return notebookRepository.save(notebook);
    }

    /**
     * Supprime le notebook apres avoir laisse chaque module nettoyer ses donnees (documents,
     * chunks, fichiers GridFS). Les hooks s'executent avant la suppression du notebook.
     */
    public void delete(String ownerId, String notebookId) {
        Notebook notebook = requireOwned(ownerId, notebookId);
        cleanupHooks.forEach(hook -> hook.beforeDelete(ownerId, notebookId));
        notebookRepository.delete(notebook);
    }

    public NotebookStatsResponse stats(String ownerId, String notebookId) {
        return NotebookStatsResponse.from(requireOwned(ownerId, notebookId), maxDocumentsPerNotebook);
    }

    /**
     * Reserve une place documentaire dans le notebook.
     *
     * <p>Operation atomique {@code findOneAndUpdate} : la condition sur le compteur est evaluee
     * et l'increment applique en une seule commande MongoDB. Si le quota est atteint, aucune
     * place n'est prise et l'appelant recoit {@link ErrorCode#DOCUMENT_LIMIT_REACHED}.</p>
     *
     * @return le notebook avec son compteur incremente
     * @throws NotFoundException si le notebook n'existe pas ou n'appartient pas au compte
     * @throws ConflictException si les {@code maxDocumentsPerNotebook} places sont deja prises
     */
    public Notebook reserveDocumentSlot(String ownerId, String notebookId) {
        requireOwned(ownerId, notebookId);

        Query query = Query.query(Criteria.where("_id").is(notebookId)
                .and("ownerId").is(ownerId)
                .and("documentCount").lt(maxDocumentsPerNotebook));
        Update update = new Update()
                .inc("documentCount", 1)
                .set("updatedAt", clock.instant());

        Notebook reserved = mongoTemplate.findAndModify(
                query,
                update,
                FindAndModifyOptions.options().returnNew(true),
                Notebook.class);

        if (reserved == null) {
            if (!notebookRepository.existsById(notebookId)) {
                throw notebookNotFound();
            }
            throw new ConflictException(
                    ErrorCode.DOCUMENT_LIMIT_REACHED,
                    "Ce notebook contient deja " + maxDocumentsPerNotebook
                            + " documents. Supprimez-en un avant d'en ajouter un autre.");
        }
        return reserved;
    }

    /**
     * Libere une place documentaire apres suppression ou echec d'ingestion.
     *
     * <p>Operation idempotente : si le compteur est deja a zero, rien n'est decremente.</p>
     */
    public void releaseDocumentSlot(String ownerId, String notebookId) {
        Query query = Query.query(Criteria.where("_id").is(notebookId)
                .and("ownerId").is(ownerId)
                .and("documentCount").gt(0));
        mongoTemplate.updateFirst(
                query,
                new Update().inc("documentCount", -1).set("updatedAt", clock.instant()),
                Notebook.class);
    }

    public int maxDocumentsPerNotebook() {
        return maxDocumentsPerNotebook;
    }

    private static NotFoundException notebookNotFound() {
        return new NotFoundException(ErrorCode.NOTEBOOK_NOT_FOUND, "Notebook introuvable.");
    }
}
