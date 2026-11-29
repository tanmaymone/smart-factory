package com.factory.edge.opcua;

import java.security.cert.X509Certificate;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.milo.opcua.stack.core.UaException;
import org.eclipse.milo.opcua.stack.core.security.CertificateValidator;

/** Per-connection attempt: records the server certificate rejected by the client trust validator. */
final class CapturingCertificateValidator implements CertificateValidator {

    private final CertificateValidator delegate;
    private final AtomicReference<X509Certificate> rejectedServerCert = new AtomicReference<>();

    CapturingCertificateValidator(CertificateValidator delegate) {
        this.delegate = delegate;
    }

    @Override
    public void validateCertificateChain(
            List<X509Certificate> certificateChain, String applicationUri, String[] applicationUris)
            throws UaException {
        try {
            delegate.validateCertificateChain(certificateChain, applicationUri, applicationUris);
        } catch (UaException e) {
            if (certificateChain != null && !certificateChain.isEmpty()) {
                rejectedServerCert.compareAndSet(null, certificateChain.get(0));
            }
            throw e;
        }
    }

    X509Certificate rejectedServerCert() {
        return rejectedServerCert.get();
    }

    boolean recordedServerRejection() {
        return rejectedServerCert.get() != null;
    }
}