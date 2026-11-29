package com.factory.edge.opcua;

/**
 * Config, policy, trust, or user-credential rejection. Fail-fast in static mode; enters SECURITY_REJECTED in
 * config-sync mode (not BACKOFF).
 */
public class OpcUaSecurityException extends OpcUaProbeException {

    private final OpcUaSecurityFailureCode failureCode;
    private final String statusName;
    private final String rejectedThumbprint;

    public OpcUaSecurityException(
            OpcUaSecurityFailureCode failureCode, String message, String statusName, String rejectedThumbprint) {
        super(message);
        this.failureCode = failureCode;
        this.statusName = statusName == null ? "" : statusName;
        this.rejectedThumbprint = rejectedThumbprint == null ? "" : rejectedThumbprint;
    }

    public OpcUaSecurityException(OpcUaSecurityFailureCode failureCode, String message) {
        this(failureCode, message, null, null);
    }

    public OpcUaSecurityException(OpcUaSecurityFailureCode failureCode, String message, Throwable cause) {
        super(message, cause);
        this.failureCode = failureCode;
        this.statusName = "";
        this.rejectedThumbprint = "";
    }

    public OpcUaSecurityFailureCode failureCode() {
        return failureCode;
    }

    public String statusName() {
        return statusName;
    }

    public String rejectedThumbprint() {
        return rejectedThumbprint;
    }
}