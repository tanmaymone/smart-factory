package com.factory.central.batchai.llm;

public class ModelClientException extends RuntimeException {

    public enum Reason {
        TIMEOUT,
        UNAVAILABLE,
        MALFORMED_OUTPUT,
        CONFIG_INVALID
    }

    private final Reason reason;

    public ModelClientException(Reason reason, String detail) {
        super(detail);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}