package com.factory.central.trend;

import java.time.Instant;

public record NumericSeriesBucket(Instant time, int sampleCount, Double max, Double avg, Double stdDev) {}