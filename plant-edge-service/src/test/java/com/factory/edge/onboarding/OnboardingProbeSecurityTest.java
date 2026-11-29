package com.factory.edge.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.edge.onboarding.OnboardingProbeResponse.TagDiagnostic;
import com.factory.edge.opcua.OnboardingOpcUaBridge;
import com.factory.edge.opcua.OpcUaProperties;
import com.factory.edge.opcua.OpcUaSecurityFailureCode;
import com.factory.edge.opcua.ProbeTestServer;
import com.factory.edge.opcua.SecuredProbeTestServer;
import com.factory.edge.opcua.SecuredProbeTestServer.ClientPki;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** M4.3 TC-4: Secured onboarding probe contract parity for {@code Sign} and {@code SignAndEncrypt}. */
@Tag("EDGE-PROBE")
@Tag("EDGE-PROBE-M43-04")
class OnboardingProbeSecurityTest {

    @TempDir Path tempDir;

    private final List<OnboardingProbeService> services = new ArrayList<>();

    @AfterEach
    void shutdownServices() {
        services.forEach(OnboardingProbeService::shutdown);
    }

    @Test
    void validatorAcceptsNoneSignAndSignAndEncryptAndRejectsOthers() {
        String url = "opc.tcp://127.0.0.1:4840/probe-secure";
        assertThat(OnboardingProbeValidator.validate(new OnboardingProbeRequest(url, "None", List.of()))
                        .rejected())
                .isFalse();
        assertThat(OnboardingProbeValidator.validate(new OnboardingProbeRequest(url, "Sign", List.of()))
                        .rejected())
                .isFalse();
        assertThat(
                        OnboardingProbeValidator.validate(
                                        new OnboardingProbeRequest(url, "SignAndEncrypt", List.of()))
                                .rejected())
                .isFalse();

        OnboardingProbeValidator.Validation invalid =
                OnboardingProbeValidator.validate(
                        new OnboardingProbeRequest(url, "Basic256Sha256", List.of()));
        assertThat(invalid.rejected()).isTrue();
        assertThat(invalid.error().code()).isEqualTo("SECURITY_MODE_UNSUPPORTED");
    }

    @Test
    void signAndEncryptUntrustedServerQuarantinesCertThenSucceedsAfterTrustPromotion()
            throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-probe-se"), "urn:smart-factory:edge:probe-se");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(true)
                        .enableSign(true)
                        .allowAnonymous(true)
                        .trustClientCert(clientPki.certificate())
                        .start()) {
            OpcUaProperties properties = new OpcUaProperties();
            properties.getSecurity().setPolicy(OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256);
            properties.getSecurity().setMode(OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT);
            properties.getSecurity().setIdentity(OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
            properties.getSecurity().setPkiDir(clientPki.pkiDir().toString());

            OnboardingProbeService service = newService(properties);
            String missingNode = "nsu=" + server.namespaceUri() + ";i=999999";
            List<String> nodeIds =
                    List.of(server.counterNodeIdText(), server.doubleNodeIdText(), missingNode);

            // 1. Untrusted server cert -> 200 envelope with SERVER_CERT_UNTRUSTED + quarantine.
            OnboardingProbeResponse untrusted = probe(service, server.endpointUrl(), "SignAndEncrypt", nodeIds);
            assertThat(untrusted.reachable()).isFalse();
            assertThat(untrusted.errorCode())
                    .isEqualTo(OpcUaSecurityFailureCode.SERVER_CERT_UNTRUSTED.name());
            assertThat(untrusted.security()).isNotNull();
            assertThat(untrusted.security().serverCertQuarantined()).isTrue();
            assertThat(untrusted.security().serverCertThumbprint())
                    .isEqualTo(server.serverCertThumbprintSha256());
            assertThat(untrusted.tags())
                    .allSatisfy(tag -> assertThat(tag.quality()).isEqualTo("UNREACHABLE"));
            try (var rejectedFiles = Files.list(clientPki.pkiDir().resolve("rejected"))) {
                assertThat(rejectedFiles.filter(Files::isRegularFile).count()).isGreaterThanOrEqualTo(1);
            }

            // 2. Trust server certificate -> SignAndEncrypt probe reads GOOD values + BAD missing node.
            SecuredProbeTestServer.trustServerCertificate(
                    clientPki.pkiDir(), server.serverCertificate());
            OnboardingProbeResponse trusted = probe(service, server.endpointUrl(), "SignAndEncrypt", nodeIds);
            assertThat(trusted.reachable()).isTrue();
            assertThat(trusted.error()).isNull();
            assertThat(trusted.errorCode()).isNull();
            assertThat(trusted.tags()).hasSize(3);

            TagDiagnostic counter = trusted.tags().get(0);
            assertThat(counter.quality()).isEqualTo("GOOD");
            assertThat(counter.dataType()).isEqualTo("Int32");
            assertThat(counter.value()).isEqualTo(1);

            TagDiagnostic dbl = trusted.tags().get(1);
            assertThat(dbl.quality()).isEqualTo("GOOD");
            assertThat(dbl.dataType()).isEqualTo("Double");
            assertThat(dbl.value()).isEqualTo(12.5d);

            TagDiagnostic missing = trusted.tags().get(2);
            assertThat(missing.quality()).isEqualTo("BAD");
            assertThat(missing.statusName()).isEqualTo("Bad_NodeIdUnknown");

            // 3. Sign mode parity on the same secured server without mutating live OpcUaProperties.
            OnboardingProbeResponse signResponse =
                    probe(service, server.endpointUrl(), "Sign", List.of(server.counterNodeIdText()));
            assertThat(signResponse.reachable()).isTrue();
            assertThat(signResponse.error()).isNull();
            assertThat(signResponse.tags()).singleElement().satisfies(tag -> {
                assertThat(tag.quality()).isEqualTo("GOOD");
                assertThat(tag.dataType()).isEqualTo("Int32");
            });
            assertThat(properties.getSecurity().getMode())
                    .isEqualTo(OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT);
        }
    }

    @Test
    void securedProbeWithUnconfiguredPkiReturnsPkiConfigInvalidBeforeDns() {
        OpcUaProperties properties = new OpcUaProperties();
        // No pki-dir configured on edge
        OnboardingProbeService service =
                new OnboardingProbeService(
                        new OnboardingOpcUaBridge(properties),
                        properties,
                        8_000L,
                        host -> {
                            throw new AssertionError("DNS must not run when PKI is missing");
                        });
        services.add(service);

        for (String mode : List.of("Sign", "SignAndEncrypt")) {
            OnboardingProbeResponse response =
                    probe(service, "opc.tcp://does-not-resolve.invalid:4840/probe", mode, List.of());
            assertThat(response.reachable()).isFalse();
            assertThat(response.errorCode())
                    .isEqualTo(OpcUaSecurityFailureCode.PKI_CONFIG_INVALID.name());
            assertThat(response.error()).contains("pki-dir");
        }
    }

    @Test
    void securedProbeAgainstNoneOnlyServerReturnsPolicyMismatchWithoutFallback() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-probe-mismatch"),
                        "urn:smart-factory:edge:probe-mismatch");

        try (ProbeTestServer plainServer = new ProbeTestServer()) {
            OpcUaProperties properties = new OpcUaProperties();
            properties.getSecurity().setPolicy(OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256);
            properties.getSecurity().setMode(OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT);
            properties.getSecurity().setPkiDir(clientPki.pkiDir().toString());
            OnboardingProbeService service = newService(properties);

            OnboardingProbeResponse response =
                    probe(
                            service,
                            plainServer.endpointUrl(),
                            "SignAndEncrypt",
                            List.of(plainServer.counterNodeIdText()));
            assertThat(response.reachable()).isFalse();
            assertThat(response.errorCode())
                    .isEqualTo(OpcUaSecurityFailureCode.POLICY_MISMATCH.name());

            // Meanwhile explicit securityMode="None" still connects to the None-only server cleanly.
            OnboardingProbeResponse noneResponse =
                    probe(
                            service,
                            plainServer.endpointUrl(),
                            "None",
                            List.of(plainServer.counterNodeIdText()));
            assertThat(noneResponse.reachable()).isTrue();
            assertThat(noneResponse.tags())
                    .singleElement()
                    .satisfies(tag -> assertThat(tag.quality()).isEqualTo("GOOD"));
        }
    }

    private OnboardingProbeService newService(OpcUaProperties properties) {
        OnboardingProbeService service =
                new OnboardingProbeService(
                        new OnboardingOpcUaBridge(properties),
                        properties,
                        8_000L,
                        InetAddress::getByName);
        services.add(service);
        return service;
    }

    private static OnboardingProbeResponse probe(
            OnboardingProbeService service,
            String endpointUrl,
            String securityMode,
            List<String> nodeIds) {
        OnboardingProbeRequest request =
                new OnboardingProbeRequest(endpointUrl, securityMode, nodeIds);
        OnboardingProbeValidator.Validation validation = OnboardingProbeValidator.validate(request);
        assertThat(validation.rejected()).isFalse();
        return service.probe(request, validation.url()).orElseThrow();
    }
}
