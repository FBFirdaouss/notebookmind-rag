package com.notebookmind.graph;

import com.notebookmind.notebook.GraphStatus;
import com.notebookmind.notebook.Notebook;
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

/**
 * Repare le statut du graphe apres un arret brutal.
 *
 * <p>Une indexation interrompue laisse le notebook en {@code INDEXING} sans tache active : le
 * client attendrait indefiniment. Au demarrage, ces notebooks passent en {@code FAILED} et
 * peuvent etre reindexes. Le graphe precedent, s'il existe, reste intact.</p>
 */
@Component
public class GraphRecoveryInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(GraphRecoveryInitializer.class);

    private final MongoTemplate mongoTemplate;
    private final Clock clock;

    public GraphRecoveryInitializer(MongoTemplate mongoTemplate, Clock clock) {
        this.mongoTemplate = mongoTemplate;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        long modified = mongoTemplate.updateMulti(
                Query.query(Criteria.where("graphStatus").is(GraphStatus.INDEXING)),
                new Update().set("graphStatus", GraphStatus.FAILED).set("updatedAt", clock.instant()),
                Notebook.class).getModifiedCount();
        if (modified > 0) {
            log.warn("{} indexation(s) de graphe interrompue(s) marquee(s) FAILED.", modified);
        }
    }
}
