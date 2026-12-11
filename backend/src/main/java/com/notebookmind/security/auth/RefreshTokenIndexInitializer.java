package com.notebookmind.security.auth;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Cree l'index TTL qui purge les refresh tokens expires.
 *
 * <p>L'index est declare explicitement plutot que via {@code @Indexed(expireAfterSeconds=...)},
 * desormais deprecie. L'operation est idempotente : {@code createIndex} ne recree pas un index
 * identique deja present.</p>
 */
@Component
public class RefreshTokenIndexInitializer implements ApplicationRunner {

    private static final String TTL_INDEX_NAME = "ttl_refresh_token_expires_at";

    private final MongoTemplate mongoTemplate;

    public RefreshTokenIndexInitializer(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        mongoTemplate.indexOps(RefreshToken.class)
                .createIndex(new Index()
                        .on("expiresAt", Sort.Direction.ASC)
                        .expire(Duration.ZERO)
                        .named(TTL_INDEX_NAME));
    }
}
