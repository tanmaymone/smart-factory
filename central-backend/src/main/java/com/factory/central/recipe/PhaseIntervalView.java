package com.factory.central.recipe;

import java.time.Instant;
import java.util.UUID;

public record PhaseIntervalView(
        UUID phaseId,
        String phaseCode,
        int sequenceOrder,
        Instant windowStart,
        Instant windowEnd,
        boolean endInclusive,
        boolean finalized) {}