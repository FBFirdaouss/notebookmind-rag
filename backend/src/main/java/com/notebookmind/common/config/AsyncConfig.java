package com.notebookmind.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * Executeurs dedies aux traitements longs.
 *
 * <p>L'ingestion documentaire et l'extraction du graphe ne doivent jamais bloquer le pool
 * HTTP de Tomcat. Les files sont bornees pour eviter une consommation memoire non maitrisee
 * sur une machine de developpement.</p>
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String INGESTION_EXECUTOR = "ingestionExecutor";
    public static final String AI_EXECUTOR = "aiExecutor";

    @Bean(name = INGESTION_EXECUTOR)
    public TaskExecutor ingestionExecutor(AppProperties properties) {
        int concurrency = properties.ingestion().workerConcurrency();
        ThreadPoolTaskExecutor executor = baseExecutor(
                "ingestion-",
                concurrency,
                properties.ingestion().queueCapacity());
        return executor;
    }

    @Bean(name = AI_EXECUTOR)
    public TaskExecutor aiExecutor(AppProperties properties) {
        int concurrency = Math.max(1, properties.ingestion().workerConcurrency());
        ThreadPoolTaskExecutor executor = baseExecutor("ai-", concurrency, concurrency * 8);
        return executor;
    }

    private static ThreadPoolTaskExecutor baseExecutor(String prefix, int concurrency, int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(concurrency);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(prefix);
        executor.setTaskDecorator(new MdcTaskDecorator());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        return executor;
    }
}
