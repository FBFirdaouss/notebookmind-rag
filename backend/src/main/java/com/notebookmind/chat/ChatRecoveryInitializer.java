package com.notebookmind.chat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.EnumSet;

/**
 * Marque en echec les messages assistants interrompus par un arret du serveur.
 *
 * <p>Aucun message ne doit rester {@code PENDING} indefiniment apres un redemarrage : le client
 * verrait une reponse fantome qui n'arrivera jamais. Le message passe en {@code FAILED} avec un
 * code explicite, et l'utilisateur peut reposer sa question.</p>
 */
@Component
public class ChatRecoveryInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ChatRecoveryInitializer.class);

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public ChatRecoveryInitializer(MongoTemplate mongoTemplate, Clock clock) {
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        Query query = Query.query(Criteria.where("status").in(EnumSet.of(
                MessageStatus.PENDING,
                MessageStatus.RETRIEVING,
                MessageStatus.GENERATING)));
        Update update = new Update()
                .set("status", MessageStatus.FAILED)
                .set("errorCode", RagChatProcessor.INTERRUPTED)
                .set("errorMessage",
                        "Generation interrompue par un arret du serveur. Reposez votre question.")
                .set("completedAt", clock.instant())
                .set("updatedAt", clock.instant());
        long modified = mongoTemplate.updateMulti(query, update, ConversationMessage.class)
                .getModifiedCount();
        if (modified > 0) {
            log.warn("{} message(s) assistant(s) interrompu(s) marque(s) FAILED.", modified);
        }
    }
}
