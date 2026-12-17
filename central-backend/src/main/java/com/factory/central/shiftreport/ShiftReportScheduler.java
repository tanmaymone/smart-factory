package com.factory.central.shiftreport;

import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ShiftReportScheduler {

    private static final Logger log = LoggerFactory.getLogger(ShiftReportScheduler.class);

    private final ShiftReportJdbcRepository repository;
    private final ShiftReportExecutionService executionService;
    private final ThreadPoolExecutor dispatcher;
    private final AtomicBoolean sweepInFlight;

    public ShiftReportScheduler(
            ShiftReportJdbcRepository repository,
            ShiftReportExecutionService executionService,
            ThreadPoolExecutor dispatcher,
            AtomicBoolean sweepInFlight) {
        this.repository = repository;
        this.executionService = executionService;
        this.dispatcher = dispatcher;
        this.sweepInFlight = sweepInFlight;
    }

    public void submitSweep() {
        if (!sweepInFlight.compareAndSet(false, true)) {
            return;
        }
        try {
            dispatcher.execute(this::runSweep);
        } catch (RejectedExecutionException ex) {
            sweepInFlight.set(false);
        }
    }

    private void runSweep() {
        try {
            for (var schedule : repository.listEnabledSchedules()) {
                executionService.sweepSchedule(schedule);
            }
        } catch (Exception ex) {
            log.warn("Shift report sweep error: {}", ex.getMessage());
        } finally {
            sweepInFlight.set(false);
        }
    }
}