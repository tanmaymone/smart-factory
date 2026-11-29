package com.factory.edge.web;

import com.factory.edge.opcua.OpcUaLinkHealth;
import com.factory.edge.opcua.OpcUaProbe;
import com.factory.edge.opcua.OpcUaTrustStoreService;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EdgeSecurityController {

    private static final Pattern THUMBPRINT =
            Pattern.compile("^[0-9a-fA-F]{40}$|^[0-9a-fA-F]{64}$");

    private final OpcUaTrustStoreService trustStore;
    private final OpcUaProbe probe;
    private final OpcUaLinkHealth linkHealth;

    public EdgeSecurityController(
            OpcUaTrustStoreService trustStore, OpcUaProbe probe, OpcUaLinkHealth linkHealth) {
        this.trustStore = trustStore;
        this.probe = probe;
        this.linkHealth = linkHealth;
    }

    @GetMapping("/api/edge/security/trust-store")
    public TrustStoreSnapshot trustStore() {
        return trustStore.snapshot();
    }

    @PostMapping("/api/edge/security/rejected/{thumbprint}/trust")
    public ResponseEntity<?> promote(@PathVariable String thumbprint) {
        ResponseEntity<EdgeApiErrorResponse> validation = validateThumbprint(thumbprint);
        if (validation != null) {
            return validation;
        }
        if (!trustStore.pkiConfigured()) {
            return error(HttpStatus.CONFLICT, "PKI_NOT_CONFIGURED", "OPC UA PKI is not configured");
        }
        try {
            trustStore.promoteRejectedCertificate(thumbprint);
        } catch (IllegalStateException e) {
            if ("REJECTED_CERT_NOT_FOUND".equals(e.getMessage())) {
                return error(HttpStatus.NOT_FOUND, "REJECTED_CERT_NOT_FOUND", "No matching quarantined certificate");
            }
            return error(HttpStatus.BAD_REQUEST, "INVALID_CERTIFICATE_FILE", e.getMessage());
        } catch (Exception e) {
            return error(HttpStatus.BAD_REQUEST, "INVALID_CERTIFICATE_FILE", e.getMessage());
        }
        probe.requestSecurityRetry();
        return ResponseEntity.ok(
                new TrustStoreActionResponse(
                        "TRUST",
                        normalize(thumbprint),
                        linkHealth.snapshot().phase(),
                        "Certificate promoted to trusted/certs"));
    }

    @DeleteMapping("/api/edge/security/rejected/{thumbprint}")
    public ResponseEntity<?> dismiss(@PathVariable String thumbprint) {
        ResponseEntity<EdgeApiErrorResponse> validation = validateThumbprint(thumbprint);
        if (validation != null) {
            return validation;
        }
        if (!trustStore.pkiConfigured()) {
            return error(HttpStatus.CONFLICT, "PKI_NOT_CONFIGURED", "OPC UA PKI is not configured");
        }
        try {
            trustStore.deleteRejectedCertificate(thumbprint);
        } catch (IllegalStateException e) {
            if ("REJECTED_CERT_NOT_FOUND".equals(e.getMessage())) {
                return error(HttpStatus.NOT_FOUND, "REJECTED_CERT_NOT_FOUND", "No matching quarantined certificate");
            }
            return error(HttpStatus.CONFLICT, "DELETE_FAILED", e.getMessage());
        } catch (Exception e) {
            return error(HttpStatus.CONFLICT, "DELETE_FAILED", e.getMessage());
        }
        return ResponseEntity.ok(
                new TrustStoreActionResponse(
                        "DISMISS",
                        normalize(thumbprint),
                        linkHealth.snapshot().phase(),
                        "Quarantined certificate removed"));
    }

    @PostMapping("/api/edge/opcua/reconnect")
    public ResponseEntity<?> reconnect() {
        if (probe.currentPhase() == OpcUaProbe.Phase.STOPPED) {
            return error(HttpStatus.CONFLICT, "PROBE_STOPPED", "OPC UA probe is stopped");
        }
        probe.requestSecurityRetry();
        return ResponseEntity.ok(
                new TrustStoreActionResponse(
                        "RECONNECT",
                        null,
                        linkHealth.snapshot().phase(),
                        "Reconnect scheduled"));
    }

    private static ResponseEntity<EdgeApiErrorResponse> validateThumbprint(String thumbprint) {
        if (thumbprint == null || !THUMBPRINT.matcher(thumbprint).matches()) {
            return error(
                    HttpStatus.BAD_REQUEST, "INVALID_THUMBPRINT", "thumbprint must be 40 or 64 hex characters");
        }
        return null;
    }

    private static String normalize(String thumbprint) {
        return thumbprint.toLowerCase(Locale.ROOT);
    }

    private static ResponseEntity<EdgeApiErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status).body(new EdgeApiErrorResponse(code, message));
    }
}