package com.factory.central.command;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.scheduling.enabled", havingValue = "true", matchIfMissing = true)
public class CriticalWriteExpirySweeper {

    private final CriticalWriteService criticalWriteService;
    private final Clock clock;

    public CriticalWriteExpirySweeper(CriticalWriteService criticalWriteService, Clock clock) {
        this.criticalWriteService = criticalWriteService;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${app.command.critical-approval-sweep-ms:5000}")
    void sweep() {
        criticalWriteService.sweepExpired(clock.instant());
    }
}