package com.factory.central.trend;

public class TrendIntervalException extends RuntimeException {

    private final String field;

    public TrendIntervalException(String message) {
        this("interval", message);
    }

    public TrendIntervalException(String field, String message) {
        super(message);
        this.field = field;
    }

    public String field() {
        return field;
    }
}