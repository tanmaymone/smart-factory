package com.factory.edge.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.edge.opcua.CertificateMetadata;
import com.factory.edge.opcua.OpcUaLinkHealth;
import com.factory.edge.opcua.OpcUaProbe;
import com.factory.edge.opcua.OpcUaProperties;
import com.factory.edge.opcua.OpcUaTrustStoreService;
import com.factory.edge.opcua.SecuredProbeTestServer;
import com.factory.edge.web.EdgeStatusSnapshot.CertificateSummary;
import com.factory.edge.web.EdgeStatusSnapshot.RejectedCertSummary;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import org.eclipse.milo.opcua.stack.core.util.SelfSignedCertificateBuilder;
import org.eclipse.milo.opcua.stack.core.util.SelfSignedCertificateGenerator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** M4.3 TC-3: local security & trust-store REST endpoints and {@code X-Edge-Local-Action} guard. */
@Tag("EDGE-SEC")
@Tag("EDGE-SEC-M43-03")
@Tag("EDGE-UI")
@WebMvcTest(controllers = EdgeSecurityController.class)
@Import({EdgeWebMvcConfig.class, EdgeLocalActionInterceptor.class})
class EdgeSecurityControllerTest {

    private static final String SHA256_SAMPLE = "a".repeat(64);

    @Autowired private MockMvc mockMvc;

    @MockitoBean private OpcUaTrustStoreService trustStore;
    @MockitoBean private OpcUaProbe probe;
    @MockitoBean private OpcUaLinkHealth linkHealth;

    @TempDir Path tempDir;

    @Test
    void getTrustStoreWorksWithoutCsrfHeaderAndExposesNoSecrets() throws Exception {
        CertificateSummary client =
                new CertificateSummary(
                        "b".repeat(64),
                        "c".repeat(40),
                        "CN=Plant Edge Client",
                        "CN=Plant Edge Client",
                        "urn:smart-factory:plant-edge",
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2030-01-01T00:00:00Z"),
                        false);
        RejectedCertSummary rejected =
                new RejectedCertSummary(
                        SHA256_SAMPLE,
                        "d".repeat(40),
                        "server.der",
                        "CN=PLC Server",
                        "CN=PLC Server",
                        Instant.parse("2026-01-01T00:00:00Z"),
                        Instant.parse("2030-01-01T00:00:00Z"),
                        Instant.parse("2026-11-28T10:00:00Z"));
        when(trustStore.snapshot())
                .thenReturn(
                        new TrustStoreSnapshot(
                                true,
                                "Basic256Sha256",
                                "SignAndEncrypt",
                                "username",
                                client,
                                null,
                                List.of(),
                                List.of(),
                                List.of(rejected)));

        mockMvc.perform(get("/api/edge/security/trust-store").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pkiConfigured").value(true))
                .andExpect(jsonPath("$.policy").value("Basic256Sha256"))
                .andExpect(jsonPath("$.mode").value("SignAndEncrypt"))
                .andExpect(jsonPath("$.identity").value("username"))
                .andExpect(jsonPath("$.clientCertificate.thumbprintSha256").value("b".repeat(64)))
                .andExpect(jsonPath("$.rejectedCertificates[0].thumbprintSha256").value(SHA256_SAMPLE))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.privateKey").doesNotExist());
    }

    @Test
    void mutatingSecurityRoutesRejectMissingOrInvalidCsrfHeader() throws Exception {
        mockMvc.perform(post("/api/edge/security/rejected/" + SHA256_SAMPLE + "/trust"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_HEADER_REQUIRED"));

        mockMvc.perform(
                        post("/api/edge/security/rejected/" + SHA256_SAMPLE + "/trust")
                                .header("X-Edge-Local-Action", "0"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_HEADER_REQUIRED"));

        mockMvc.perform(delete("/api/edge/security/rejected/" + SHA256_SAMPLE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_HEADER_REQUIRED"));

        mockMvc.perform(post("/api/edge/opcua/reconnect"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_HEADER_REQUIRED"));

        verify(probe, never()).requestSecurityRetry();
    }

    @Test
    void promoteDismissAndReconnectEnforceValidationAndTriggerRetry() throws Exception {
        when(trustStore.pkiConfigured()).thenReturn(true);
        when(linkHealth.snapshot())
                .thenReturn(
                        new OpcUaLinkHealth.Snapshot(
                                OpcUaLinkHealth.DISCONNECTED,
                                "SECURITY_REJECTED",
                                "untrusted",
                                null,
                                "SERVER_CERT_UNTRUSTED"));
        when(probe.currentPhase()).thenReturn(OpcUaProbe.Phase.SECURITY_REJECTED);

        // Invalid thumbprint -> 400 INVALID_THUMBPRINT
        mockMvc.perform(
                        post("/api/edge/security/rejected/not-a-hex-thumbprint/trust")
                                .header("X-Edge-Local-Action", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_THUMBPRINT"));

        // Promote known thumbprint -> 200 TRUST + triggers security retry
        mockMvc.perform(
                        post("/api/edge/security/rejected/" + SHA256_SAMPLE.toUpperCase() + "/trust")
                                .header("X-Edge-Local-Action", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("TRUST"))
                .andExpect(jsonPath("$.thumbprintSha256").value(SHA256_SAMPLE))
                .andExpect(jsonPath("$.phase").value("SECURITY_REJECTED"));
        verify(trustStore).promoteRejectedCertificate(SHA256_SAMPLE.toUpperCase());
        verify(probe).requestSecurityRetry();

        // Unknown thumbprint on dismiss -> 404 REJECTED_CERT_NOT_FOUND
        doThrow(new IllegalStateException("REJECTED_CERT_NOT_FOUND"))
                .when(trustStore)
                .deleteRejectedCertificate(SHA256_SAMPLE);
        mockMvc.perform(
                        delete("/api/edge/security/rejected/" + SHA256_SAMPLE)
                                .header("X-Edge-Local-Action", "1"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("REJECTED_CERT_NOT_FOUND"));

        // Reconnect while stopped -> 409 PROBE_STOPPED
        when(probe.currentPhase()).thenReturn(OpcUaProbe.Phase.STOPPED);
        mockMvc.perform(post("/api/edge/opcua/reconnect").header("X-Edge-Local-Action", "1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PROBE_STOPPED"));

        // Reconnect while active -> 200 RECONNECT
        when(probe.currentPhase()).thenReturn(OpcUaProbe.Phase.SECURITY_REJECTED);
        mockMvc.perform(post("/api/edge/opcua/reconnect").header("X-Edge-Local-Action", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("RECONNECT"));
    }

    @Test
    void trustStoreServiceAtomicallyPromotesAndDismissesOnDisk() throws Exception {
        SecuredProbeTestServer.ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-disk"), "urn:smart-factory:edge:disk-test");
        KeyPair serverKeys = SelfSignedCertificateGenerator.generateRsaKeyPair(2048);
        X509Certificate serverCert =
                new SelfSignedCertificateBuilder(serverKeys)
                        .setCommonName("Quarantined Server")
                        .setApplicationUri("urn:factory:quarantined-server")
                        .build();
        String sha256 = CertificateMetadata.thumbprintSha256(serverCert);

        Path rejectedFile = clientPki.pkiDir().resolve("rejected").resolve(sha256 + ".der");
        Files.write(rejectedFile, serverCert.getEncoded());

        OpcUaProperties properties = new OpcUaProperties();
        properties.getSecurity().setPolicy(OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256);
        properties.getSecurity().setMode(OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT);
        properties.getSecurity().setPkiDir(clientPki.pkiDir().toString());
        OpcUaTrustStoreService realService = new OpcUaTrustStoreService(properties);

        assertThat(realService.securityStatus().rejectedCertCount()).isEqualTo(1);
        assertThat(realService.securityStatus().trustedCertCount()).isZero();

        realService.promoteRejectedCertificate(sha256);
        assertThat(Files.exists(rejectedFile)).isFalse();
        assertThat(
                        Files.isRegularFile(
                                clientPki
                                        .pkiDir()
                                        .resolve("trusted")
                                        .resolve("certs")
                                        .resolve(sha256 + ".der")))
                .isTrue();
        assertThat(realService.securityStatus().trustedCertCount()).isEqualTo(1);
        assertThat(realService.securityStatus().rejectedCertCount()).isZero();

        // Write a second rejected cert and dismiss it.
        Path secondRejected = clientPki.pkiDir().resolve("rejected").resolve("dismiss-me.der");
        Files.write(secondRejected, serverCert.getEncoded());
        realService.deleteRejectedCertificate(sha256);
        assertThat(Files.exists(secondRejected)).isFalse();
        assertThat(realService.securityStatus().rejectedCertCount()).isZero();
    }
}
