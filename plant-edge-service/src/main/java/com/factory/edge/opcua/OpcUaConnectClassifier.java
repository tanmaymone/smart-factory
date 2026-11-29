package com.factory.edge.opcua;

import java.util.concurrent.ExecutionException;
import org.eclipse.milo.opcua.stack.core.StatusCodes;
import org.eclipse.milo.opcua.stack.core.UaException;
import org.eclipse.milo.opcua.stack.core.types.builtin.StatusCode;

final class OpcUaConnectClassifier {

    private OpcUaConnectClassifier() {}

    static RuntimeException classifyConnectFailure(
            ExecutionException e, CapturingCertificateValidator validator, OpcUaProperties.SecurityConfig security) {
        Throwable cause = e.getCause() == null ? e : e.getCause();
        UaException ua = findUaException(cause);
        if (ua != null) {
            return classifyUaException(ua, validator, security);
        }
        if (validator != null && validator.recordedServerRejection()) {
            String thumb =
                    validator.rejectedServerCert() == null
                            ? ""
                            : CertificateMetadata.thumbprintSha256(validator.rejectedServerCert());
            return new OpcUaSecurityException(
                    OpcUaSecurityFailureCode.SERVER_CERT_UNTRUSTED,
                    "Bad_CertificateUntrusted: server certificate is not trusted",
                    "Bad_CertificateUntrusted",
                    thumb);
        }
        return new OpcUaUnavailableException("OPC UA connect failed: " + rootMessage(cause), cause);
    }

    private static UaException findUaException(Throwable throwable) {
        Throwable current = throwable;
        int depth = 0;
        while (current != null && depth++ < 16) {
            if (current instanceof UaException ua) {
                return ua;
            }
            current = current.getCause();
        }
        return null;
    }

    static RuntimeException classifyUaException(
            UaException ua, CapturingCertificateValidator validator, OpcUaProperties.SecurityConfig security) {
        StatusCode status = ua.getStatusCode();
        if (status == null) {
            return new OpcUaUnavailableException(ua.getMessage(), ua);
        }
        long code = status.getValue();
        String statusName = TagReading.symbolicName(status);
        if (isUserAuthFailure(code)) {
            return new OpcUaSecurityException(
                    OpcUaSecurityFailureCode.USER_AUTH_REJECTED,
                    statusName + ": " + (ua.getMessage() == null ? ua.toString() : ua.getMessage()),
                    statusName,
                    null);
        }
        if (isUntrustedServerCert(code, validator)) {
            String thumb = "";
            if (validator != null && validator.rejectedServerCert() != null) {
                thumb = CertificateMetadata.thumbprintSha256(validator.rejectedServerCert());
            }
            return new OpcUaSecurityException(
                    OpcUaSecurityFailureCode.SERVER_CERT_UNTRUSTED,
                    statusName + ": server certificate is not trusted",
                    statusName,
                    thumb);
        }
        if (code == StatusCodes.Bad_SecurityChecksFailed) {
            return new OpcUaSecurityException(
                    OpcUaSecurityFailureCode.CLIENT_CERT_REJECTED,
                    statusName + ": server rejected the edge client certificate",
                    statusName,
                    null);
        }
        if (isTransient(code)) {
            return new OpcUaUnavailableException(
                    statusName + ": " + (ua.getMessage() == null ? ua.toString() : ua.getMessage()), ua);
        }
        return new OpcUaProbeException(
                statusName + ": " + (ua.getMessage() == null ? ua.toString() : ua.getMessage()), ua);
    }

    private static boolean isUntrustedServerCert(long code, CapturingCertificateValidator validator) {
        if (validator != null && validator.recordedServerRejection()) {
            return true;
        }
        return code == StatusCodes.Bad_CertificateUntrusted
                || code == StatusCodes.Bad_CertificateChainIncomplete
                || code == StatusCodes.Bad_CertificateTimeInvalid
                || code == StatusCodes.Bad_CertificateRevoked
                || code == StatusCodes.Bad_CertificateHostNameInvalid
                || code == StatusCodes.Bad_CertificateUriInvalid
                || code == StatusCodes.Bad_CertificateUseNotAllowed;
    }

    private static boolean isUserAuthFailure(long code) {
        return code == StatusCodes.Bad_UserAccessDenied
                || code == StatusCodes.Bad_IdentityTokenInvalid
                || code == StatusCodes.Bad_IdentityTokenRejected
                || code == StatusCodes.Bad_UserSignatureInvalid;
    }

    private static boolean isTransient(long code) {
        return code == StatusCodes.Bad_SessionClosed
                || code == StatusCodes.Bad_ConnectionClosed
                || code == StatusCodes.Bad_Timeout
                || code == StatusCodes.Bad_NoCommunication
                || code == StatusCodes.Bad_ServerNotConnected;
    }

    private static String rootMessage(Throwable cause) {
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }
}