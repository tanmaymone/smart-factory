package com.factory.edge.opcua;

/** Stable OPC UA security / trust failure codes surfaced on edge diagnostics and onboarding probe. */
public enum OpcUaSecurityFailureCode {
    PKI_CONFIG_INVALID,
    POLICY_MISMATCH,
    SERVER_CERT_UNTRUSTED,
    CLIENT_CERT_REJECTED,
    USER_AUTH_REJECTED
}