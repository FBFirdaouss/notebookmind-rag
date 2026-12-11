package com.notebookmind.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.auditing.DateTimeProvider;
import org.springframework.data.mongodb.config.EnableMongoAuditing;

import java.time.Clock;
import java.util.Optional;

/**
 * Configuration MongoDB et horloge applicative.
 *
 * <p>L'audit MongoDB (@CreatedDate / @LastModifiedDate) est active pour les futurs documents
 * metier. Une {@link Clock} injectable permet de tester les regles temporelles de facon
 * deterministe (notamment l'expiration des refresh tokens).</p>
 */
@Configuration
@EnableMongoAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
public class MongoConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public DateTimeProvider auditingDateTimeProvider(Clock clock) {
        return () -> Optional.of(clock.instant());
    }
}
