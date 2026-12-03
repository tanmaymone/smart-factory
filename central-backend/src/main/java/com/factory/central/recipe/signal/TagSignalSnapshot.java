package com.factory.central.recipe.signal;

import java.time.Instant;

public record TagSignalSnapshot(
        String tagCode,
        String unit,
        DerivativeMode mode,
        SignalStatus status,
        Double filteredValue,
        Double d1Value,
        Double d2Value,
        Double r2,
        int sampleCount,
        int minSamplesRequired,
        int windowSec,
        boolean valid,
        Instant lastSampleAt,
        Instant lastIngestedAt,
        String resetReason,
        Instant lastReplayAt,
        long replayCount) {}