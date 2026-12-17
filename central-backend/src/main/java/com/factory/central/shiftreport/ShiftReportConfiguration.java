package com.factory.central.shiftreport;

import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration
@EnableConfigurationProperties(ShiftReportProperties.class)
public class ShiftReportConfiguration {

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnProperty(name = "app.shiftreport.enabled", havingValue = "true")
    public ThreadPoolExecutor shiftreportDispatcher() {
        return new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1), new ThreadPoolExecutor.AbortPolicy());
    }

    @Bean
    @ConditionalOnProperty(name = "app.shiftreport.enabled", havingValue = "true")
    public ShiftReportScheduler shiftReportScheduler(
            ShiftReportJdbcRepository repository,
            ShiftReportExecutionService executionService,
            ThreadPoolExecutor shiftreportDispatcher) {
        return new ShiftReportScheduler(repository, executionService, shiftreportDispatcher, new AtomicBoolean());
    }

    @Configuration
    @ConditionalOnProperty(name = {"app.scheduling.enabled", "app.shiftreport.enabled"}, havingValue = "true")
    static class ShiftReportSchedulerRegistration {

        private final ShiftReportScheduler scheduler;

        ShiftReportSchedulerRegistration(ShiftReportScheduler scheduler) {
            this.scheduler = scheduler;
        }

        @Scheduled(fixedDelayString = "${app.shiftreport.sweep-ms:60000}")
        public void tick() {
            scheduler.submitSweep();
        }
    }
}