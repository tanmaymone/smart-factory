package com.factory.central.recipe;

public record PhaseSignalAggregateView(
        String tagCode,
        Double peakAbsD1,
        Double peakAbsD2,
        Double meanD1,
        Double meanD2,
        long validDerivativeCount,
        Double meanR2) {}