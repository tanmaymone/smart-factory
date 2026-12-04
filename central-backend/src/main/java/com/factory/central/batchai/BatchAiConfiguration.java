package com.factory.central.batchai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableConfigurationProperties(BatchAiProperties.class)
public class BatchAiConfiguration {

    private static final Logger log = LoggerFactory.getLogger(BatchAiConfiguration.class);

    @Bean
    @Qualifier("batchAiExtractionExecutor")
    ThreadPoolTaskExecutor batchAiExtractionExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(128);
        executor.setThreadNamePrefix("batch-ai-extract-");
        executor.setRejectedExecutionHandler((r, e) ->
                log.warn("batch-ai extraction queue saturated; rejecting task (bounded executor)"));
        executor.initialize();
        return executor;
    }
}