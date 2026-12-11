package com.notebookmind.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

import java.time.Clock;

/**
 * Configuration MongoDB et horloge applicative.
 *
 * <p>L'audit MongoDB (@CreatedDate / @LastModifiedDate) est active pour les futurs documents
 * metier. Une {@link Clock} injectable permet de tester les regles temporelles de facon
 * deterministe (notamment l'expiration des refresh tokens).</p>
 */
@Configuration
@EnableMongoAuditing
public class MongoConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
