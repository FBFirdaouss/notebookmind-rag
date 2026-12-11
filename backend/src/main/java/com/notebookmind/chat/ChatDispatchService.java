package com.notebookmind.chat;

import com.notebookmind.common.config.AsyncConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;

/**
 * Soumet la generation d'une reponse a l'executeur IA, hors du pool HTTP.
 *
 * <p>Si la file est saturee, le message passe en {@code FAILED} avec un code explicite : il ne
 * reste jamais silencieusement en {@code PENDING}.</p>
 */
@Service
public class ChatDispatchService {

    private static final Logger log = LoggerFactory.getLogger(ChatDispatchService.class);

    private final RagChatProcessor processor;
    private final MongoTemplate mongoTemplate;
    private final TaskExecutor executor;
    private final Clock clock;

    public ChatDispatchService(RagChatProcessor processor,
                               MongoTemplate mongoTemplate,
                               @Qualifier(AsyncConfig.AI_EXECUTOR) TaskExecutor executor,
                               Clock clock) {
        this.processor = processor;
        this.mongoTemplate = mongoTemplate;
        this.executor = executor;
        this.clock = clock;
    }

    public void submit(String assistantMessageId) {
        try {
            executor.execute(() -> processor.process(assistantMessageId));
        } catch (TaskRejectedException exception) {
            log.error("File IA saturee : message {} non traite.", assistantMessageId);
            Instant now = clock.instant();
            Query query = Query.query(Criteria.where("_id").is(assistantMessageId)
                    .and("status").in(EnumSet.of(
                            MessageStatus.PENDING,
                            MessageStatus.RETRIEVING,
                            MessageStatus.GENERATING)));
            Update update = new Update()
                    .set("status", MessageStatus.FAILED)
                    .set("errorCode", "CHAT_QUEUE_SATURATED")
                    .set("errorMessage", "Le service de generation est sature. Reessayez.")
                    .set("completedAt", now)
                    .set("updatedAt", now);
            mongoTemplate.updateFirst(query, update, ConversationMessage.class);
        }
    }
}
