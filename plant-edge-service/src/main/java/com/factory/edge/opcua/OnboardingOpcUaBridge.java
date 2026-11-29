package com.factory.edge.opcua;

import org.eclipse.milo.opcua.stack.core.types.structured.EndpointDescription;
import org.springframework.stereotype.Component;

/**
 * Package boundary for the onboarding probe. {@link OpcUaClientFactory} is package-private, so the
 * probe service in {@code com.factory.edge.onboarding} reaches its probe overloads through this
 * bean. Teardown stops at the probe client's own {@code disconnect()}: the probe shares the JVM
 * stack with the live {@link OpcUaProbe} subscription client.
 */
@Component
public class OnboardingOpcUaBridge {

    private final OpcUaProperties properties;

    public OnboardingOpcUaBridge(OpcUaProperties properties) {
        this.properties = properties;
    }

    /** Null when the security mode can be attempted; otherwise a concise operator message. */
    public String pkiFailure(String securityMode) {
        return OpcUaClientFactory.probePkiFailure(properties, securityMode);
    }

    /** Must be called from an {@code opcua-probe-io} worker, never the probe thread. */
    public EndpointDescription discoverAndRewriteForProbe(
            String canonicalDialUrl, String securityMode, long timeoutMs) throws Exception {
        return OpcUaClientFactory.discoverAndRewriteForProbe(
                canonicalDialUrl, securityMode, properties, timeoutMs);
    }

    public OpcUaClientLease createForProbe(
            EndpointDescription rewritten,
            String canonicalDialUrl,
            String securityMode,
            long timeoutMs) {
        return OpcUaClientFactory.createForProbe(
                        rewritten, canonicalDialUrl, securityMode, properties, timeoutMs)
                .toLease();
    }

    public RuntimeException classifyConnectFailure(Exception executionException) {
        return classifyConnectFailure(executionException, null);
    }

    public RuntimeException classifyConnectFailure(
            Exception executionException, OpcUaClientLease lease) {
        if (executionException instanceof java.util.concurrent.ExecutionException ee) {
            CapturingCertificateValidator validator = lease == null ? null : lease.validator();
            return OpcUaConnectClassifier.classifyConnectFailure(
                    ee, validator, properties.getSecurity());
        }
        return new OpcUaProbeException(executionException.getMessage(), executionException);
    }
}