package com.factory.central.recipe;

import com.factory.central.recipe.signal.BatchSignalMetricWriter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableConfigurationProperties(RecipeProperties.class)
public class RecipeConfiguration {

    @Bean
    BatchSignalFlushScheduler batchSignalFlushScheduler(BatchSignalMetricWriter writer) {
        return new BatchSignalFlushScheduler(writer);
    }

    static final class BatchSignalFlushScheduler {
        private final BatchSignalMetricWriter writer;

        BatchSignalFlushScheduler(BatchSignalMetricWriter writer) {
            this.writer = writer;
        }

        @Scheduled(fixedDelayString = "${app.recipe.signal.persist-flush-interval-ms:500}")
        void flush() {
            writer.scheduledFlush();
        }
    }
}