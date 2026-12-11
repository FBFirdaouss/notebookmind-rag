package com.notebookmind;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Point d'entree du backend NotebookMind.
 *
 * <p>L'application est un monolithe modulaire : chaque domaine (auth, notebook, document,
 * ingestion, rag, graph, chat) est isole dans son package et ne communique que par des
 * services ou des interfaces explicites.</p>
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class NotebookMindApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotebookMindApplication.class, args);
    }
}
