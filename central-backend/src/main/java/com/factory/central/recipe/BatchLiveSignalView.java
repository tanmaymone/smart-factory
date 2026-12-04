package com.factory.central.recipe;

public record BatchLiveSignalView(
        String tagCode,
        BatchLiveSignalStatus status,
        boolean valid,
        Double filteredValue,
        Double d1,
        Double d2,
        Double r2,
        int sampleCount,
        int minSamplesRequired,
        String resetReason) {}