package com.factory.edge.opcua;

import org.eclipse.milo.opcua.sdk.client.OpcUaClient;

/** Short-lived OPC UA client plus PKI resources that must be closed after probe or session teardown. */
public final class OpcUaClientLease {

    private final OpcUaClient client;
    private final AutoCloseable trustListCloseable;
    private final CapturingCertificateValidator validator;

    public OpcUaClientLease(OpcUaClient client, AutoCloseable trustListCloseable) {
        this(client, trustListCloseable, null);
    }

    OpcUaClientLease(
            OpcUaClient client,
            AutoCloseable trustListCloseable,
            CapturingCertificateValidator validator) {
        this.client = client;
        this.trustListCloseable = trustListCloseable;
        this.validator = validator;
    }

    public OpcUaClient client() {
        return client;
    }

    public AutoCloseable trustListCloseable() {
        return trustListCloseable;
    }

    CapturingCertificateValidator validator() {
        return validator;
    }
}