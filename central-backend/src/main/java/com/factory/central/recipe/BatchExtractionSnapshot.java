package com.factory.central.recipe;

import java.time.Instant;
import java.util.List;

public record BatchExtractionSnapshot(
        BatchRunProfileView batchRun,
        BatchLifecycleSnapshot lifecycle,
        Instant asOf,
        List<PhaseIntervalView> intervals) {}