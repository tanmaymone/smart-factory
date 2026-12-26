package com.factory.edge.opcua;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.factory.edge.buffer.StoreAndForwardQueue;
import com.factory.edge.command.CommandDispatcher;
import com.factory.edge.config.ActiveTagCatalog;
import com.factory.edge.config.EdgeApplyState;
import com.factory.edge.config.EdgeConfigProperties;
import com.factory.edge.config.EdgeConfigSync;
import com.factory.edge.config.EdgeManifest;
import com.factory.edge.opcua.SecuredProbeTestServer.ClientPki;
import com.factory.edge.opcua.SecuredProbeTestServer.UserIdentityFiles;
import com.factory.edge.web.TrustStoreSnapshot;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * M4.3 protocol verification for OPC UA security policies, user identities, trust quarantine, and
 * {@code SECURITY_REJECTED} recovery (TC-1 and TC-2).
 */
@Tag("EDGE-SEC")
class OpcUaSecurityProtocolTest {

    @TempDir Path tempDir;

    // ---- TC-1: EDGE-SEC-M43-01 (Sign / SignAndEncrypt, identities, policy guardrails) ----

    @Test
    @Tag("EDGE-SEC-M43-01")
    void basic256Sha256SignAndEncryptAnonymousReadsAndSubscribes() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-se-anon"), "urn:smart-factory:edge:se-anon");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(true)
                        .enableSign(true)
                        .allowAnonymous(true)
                        .trustClientCert(clientPki.certificate())
                        .start()) {
            SecuredProbeTestServer.trustServerCertificate(
                    clientPki.pkiDir(), server.serverCertificate());

            OpcUaProperties properties =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
            properties.setTags(List.of(tag("VALVE_101_POS", server.counterNodeIdText())));

            assertReadAndChangeFlow(server, properties);
        }
    }

    @Test
    @Tag("EDGE-SEC-M43-01")
    void basic256Sha256SignUsernameViaPasswordFileReadsAndSubscribes() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-sign-user"), "urn:smart-factory:edge:sign-user");
        Path passwordFile = tempDir.resolve("opcua-password.txt");
        Files.writeString(passwordFile, "super-secret-plc-pass\n");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(false)
                        .enableSign(true)
                        .allowAnonymous(false)
                        .username("plc-edge", "super-secret-plc-pass")
                        .trustClientCert(clientPki.certificate())
                        .start()) {
            SecuredProbeTestServer.trustServerCertificate(
                    clientPki.pkiDir(), server.serverCertificate());

            OpcUaProperties properties =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN,
                            OpcUaProperties.SecurityConfig.IDENTITY_USERNAME);
            properties.getSecurity().setUsername("plc-edge");
            properties.getSecurity().setPasswordFile(passwordFile.toString());
            properties.setTags(List.of(tag("VALVE_101_POS", server.counterNodeIdText())));

            assertReadAndChangeFlow(server, properties);
        }
    }

    @Test
    @Tag("EDGE-SEC-M43-01")
    void basic256Sha256SignAndEncryptX509ReadsAndSubscribes() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-x509"), "urn:smart-factory:edge:x509");
        UserIdentityFiles userIdentity =
                SecuredProbeTestServer.generateUserIdentity(
                        tempDir.resolve("user-id"), "edge-operator");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(true)
                        .enableSign(false)
                        .allowAnonymous(false)
                        .trustClientCert(clientPki.certificate())
                        .trustUserCert(userIdentity.certificate())
                        .start()) {
            SecuredProbeTestServer.trustServerCertificate(
                    clientPki.pkiDir(), server.serverCertificate());

            OpcUaProperties properties =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_X509);
            properties.getSecurity().setUserCertPath(userIdentity.certPath().toString());
            properties.getSecurity().setUserKeyPath(userIdentity.keyPath().toString());
            properties.setTags(List.of(tag("VALVE_101_POS", server.counterNodeIdText())));

            assertReadAndChangeFlow(server, properties);
        }
    }

    @Test
    @Tag("EDGE-SEC-M43-01")
    void wrongUsernameOrUntrustedX509UserRejectedWithUserAuthRejected() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-bad-auth"), "urn:smart-factory:edge:bad-auth");
        UserIdentityFiles trustedUser =
                SecuredProbeTestServer.generateUserIdentity(
                        tempDir.resolve("trusted-user"), "trusted-op");
        UserIdentityFiles rogueUser =
                SecuredProbeTestServer.generateUserIdentity(
                        tempDir.resolve("rogue-user"), "rogue-op");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(true)
                        .enableSign(false)
                        .allowAnonymous(false)
                        .username("plc-edge", "correct-password")
                        .trustClientCert(clientPki.certificate())
                        .trustUserCert(trustedUser.certificate())
                        .start()) {
            SecuredProbeTestServer.trustServerCertificate(
                    clientPki.pkiDir(), server.serverCertificate());

            OpcUaProperties badPass =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_USERNAME);
            badPass.getSecurity().setUsername("plc-edge");
            badPass.getSecurity().setPassword("wrong-password");
            badPass.setTags(List.of(tag("VALVE_101_POS", server.counterNodeIdText())));

            MiloOpcUaSession badPassSession = new MiloOpcUaSession(badPass);
            try {
                assertThatThrownBy(
                                () -> badPassSession.start(badPass.getTags(), r -> {}, gen -> {}))
                        .isInstanceOf(OpcUaSecurityException.class)
                        .satisfies(
                                ex ->
                                        assertThat(((OpcUaSecurityException) ex).failureCode())
                                                .isEqualTo(
                                                        OpcUaSecurityFailureCode
                                                                .USER_AUTH_REJECTED));
            } finally {
                badPassSession.close();
            }

            OpcUaProperties badX509 =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_X509);
            badX509.getSecurity().setUserCertPath(rogueUser.certPath().toString());
            badX509.getSecurity().setUserKeyPath(rogueUser.keyPath().toString());
            badX509.setTags(List.of(tag("VALVE_101_POS", server.counterNodeIdText())));

            MiloOpcUaSession badX509Session = new MiloOpcUaSession(badX509);
            try {
                assertThatThrownBy(
                                () -> badX509Session.start(badX509.getTags(), r -> {}, gen -> {}))
                        .isInstanceOf(OpcUaSecurityException.class)
                        .satisfies(
                                ex ->
                                        assertThat(((OpcUaSecurityException) ex).failureCode())
                                                .isEqualTo(
                                                        OpcUaSecurityFailureCode
                                                                .USER_AUTH_REJECTED));
            } finally {
                badX509Session.close();
            }
        }
    }

    @Test
    @Tag("EDGE-SEC-M43-01")
    void signWithPlaintextUsernameTokenPolicyRejectedWithPolicyMismatch() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-plain-user"), "urn:smart-factory:edge:plain-user");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(false)
                        .enableSign(true)
                        .allowAnonymous(false)
                        .username("plc-edge", "secret")
                        .plaintextUsernamePolicy(true)
                        .trustClientCert(clientPki.certificate())
                        .start()) {
            SecuredProbeTestServer.trustServerCertificate(
                    clientPki.pkiDir(), server.serverCertificate());

            OpcUaProperties properties =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN,
                            OpcUaProperties.SecurityConfig.IDENTITY_USERNAME);
            properties.getSecurity().setUsername("plc-edge");
            properties.getSecurity().setPassword("secret");
            properties.setTags(List.of(tag("VALVE_101_POS", server.counterNodeIdText())));

            MiloOpcUaSession session = new MiloOpcUaSession(properties);
            try {
                assertThatThrownBy(() -> session.start(properties.getTags(), r -> {}, gen -> {}))
                        .isInstanceOf(OpcUaSecurityException.class)
                        .satisfies(
                                ex ->
                                        assertThat(((OpcUaSecurityException) ex).failureCode())
                                                .isEqualTo(
                                                        OpcUaSecurityFailureCode.POLICY_MISMATCH));
            } finally {
                session.close();
            }
        }
    }

    @Test
    @Tag("EDGE-SEC-M43-01")
    void weakPoliciesInvalidCombinationsAndNoFallbackToNoneAreEnforced() throws Exception {
        OpcUaProperties.SecurityConfig weak = new OpcUaProperties.SecurityConfig();
        weak.setPolicy("Basic128Rsa15");
        assertThatThrownBy(weak::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Basic128Rsa15");

        OpcUaProperties.SecurityConfig noneWithUser = new OpcUaProperties.SecurityConfig();
        noneWithUser.setPolicy("None");
        noneWithUser.setIdentity("username");
        noneWithUser.setUsername("op");
        noneWithUser.setPassword("secret");
        assertThatThrownBy(noneWithUser::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("anonymous");

        OpcUaProperties.SecurityConfig masked = new OpcUaProperties.SecurityConfig();
        masked.setUsername("op");
        masked.setPassword("super-secret-value");
        masked.setUserKeyPath("/pki/user-private.pem");
        assertThat(masked.toString())
                .doesNotContain("super-secret-value")
                .doesNotContain("/pki/user-private.pem")
                .contains("password=****")
                .contains("userKeyPath=****");

        // No silent fallback to None when server only exposes SecurityPolicy.None.
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-no-fallback"), "urn:smart-factory:edge:no-fallback");
        try (ProbeTestServer plainServer = new ProbeTestServer()) {
            OpcUaProperties properties =
                    securedProperties(
                            plainServer.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
            properties.setTags(List.of(tag("VALVE_101_POS", plainServer.counterNodeIdText())));

            MiloOpcUaSession session = new MiloOpcUaSession(properties);
            try {
                assertThatThrownBy(() -> session.start(properties.getTags(), r -> {}, gen -> {}))
                        .isInstanceOf(OpcUaSecurityException.class)
                        .satisfies(
                                ex ->
                                        assertThat(((OpcUaSecurityException) ex).failureCode())
                                                .isEqualTo(
                                                        OpcUaSecurityFailureCode.POLICY_MISMATCH));
            } finally {
                session.close();
            }
        }
    }

    // ---- TC-2: EDGE-SEC-M43-02 (Quarantine, SECURITY_REJECTED, trust promote & trust watch) ----

    @Test
    @Tag("EDGE-SEC-M43-02")
    void untrustedServerQuarantinedAndRecoveredViaTrustPromotion() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-quarantine"), "urn:smart-factory:edge:quarantine");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(true)
                        .enableSign(false)
                        .allowAnonymous(true)
                        .trustClientCert(clientPki.certificate())
                        .start()) {
            // Leave client trusted/certs empty on commissioning.
            OpcUaProperties properties =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
            OpcUaProperties.TagConfig counterTag = tag("VALVE_101_POS", server.counterNodeIdText());

            EdgeConfigProperties edgeConfig = new EdgeConfigProperties();
            edgeConfig.setConfigSyncEnabled(true);
            edgeConfig.setSiteId("INDORE");

            EdgeConfigSync configSync = mock(EdgeConfigSync.class);
            when(configSync.desiredOrNull())
                    .thenReturn(
                            new EdgeManifest(
                                    "INDORE", "ACTIVE", 1L, "hash-1", List.of(counterTag), "{}"));

            ActiveTagCatalog catalog = new ActiveTagCatalog();
            EdgeApplyState applyState = new EdgeApplyState();
            CommandDispatcher dispatcher = mock(CommandDispatcher.class);
            OpcUaLinkHealth linkHealth = new OpcUaLinkHealth();
            TagObservationStore observations = new TagObservationStore(catalog);
            OpcUaTrustStoreService trustStore = new OpcUaTrustStoreService(properties);
            MiloOpcUaSession session = new MiloOpcUaSession(properties);

            ScheduledExecutorService executor =
                    Executors.newSingleThreadScheduledExecutor(
                            r -> {
                                Thread t = new Thread(r, "opcua-sec-test-1");
                                t.setDaemon(true);
                                return t;
                            });
            StoreAndForwardQueue queue = mock(StoreAndForwardQueue.class);
            OpcUaDiagnosticsSink diagnostics = new OpcUaDiagnosticsSink(linkHealth, observations);
            OpcUaProbe probe =
                    new OpcUaProbe(
                            properties,
                            session,
                            queue,
                            diagnostics,
                            new ReadingPipeline(diagnostics, queue),
                            executor,
                            true,
                            new OpcUaProbe.SyncDeps(
                                    edgeConfig, configSync, catalog, applyState, dispatcher),
                            trustStore);

            try {
                probe.start();

                // Server cert must be rejected and quarantined — never auto-trusted.
                await().atMost(Duration.ofSeconds(10))
                        .untilAsserted(
                                () -> {
                                    assertThat(probe.currentPhase())
                                            .isEqualTo(OpcUaProbe.Phase.SECURITY_REJECTED);
                                    assertThat(linkHealth.snapshot().securityErrorCode())
                                            .isEqualTo(
                                                    OpcUaSecurityFailureCode.SERVER_CERT_UNTRUSTED
                                                            .name());
                                });

                TrustStoreSnapshot beforePromote = trustStore.snapshot();
                assertThat(beforePromote.trustedCertificates()).isEmpty();
                assertThat(beforePromote.rejectedCertificates())
                        .singleElement()
                        .satisfies(
                                rejected ->
                                        assertThat(rejected.thumbprintSha256())
                                                .isEqualTo(server.serverCertThumbprintSha256()));

                // Config-sync reconcile must be a no-op while in SECURITY_REJECTED.
                probe.requestReconcile();
                assertThat(probe.currentPhase()).isEqualTo(OpcUaProbe.Phase.SECURITY_REJECTED);

                // Promote quarantined server cert and trigger retry.
                trustStore.promoteRejectedCertificate(server.serverCertThumbprintSha256());
                probe.requestSecurityRetry();

                await().atMost(Duration.ofSeconds(10))
                        .untilAsserted(
                                () -> {
                                    assertThat(probe.currentPhase()).isEqualTo(OpcUaProbe.Phase.UP);
                                    assertThat(linkHealth.snapshot().status())
                                            .isEqualTo(OpcUaLinkHealth.CONNECTED);
                                    assertThat(linkHealth.snapshot().securityErrorCode()).isNull();
                                });

                TrustStoreSnapshot afterPromote = trustStore.snapshot();
                assertThat(afterPromote.rejectedCertificates()).isEmpty();
                assertThat(afterPromote.trustedCertificates())
                        .singleElement()
                        .satisfies(
                                trusted ->
                                        assertThat(trusted.thumbprintSha256())
                                                .isEqualTo(server.serverCertThumbprintSha256()));

                server.setCounter(77);
                await().atMost(Duration.ofSeconds(5))
                        .untilAsserted(
                                () -> {
                                    TagObservationStore.Observation obs =
                                            observations.get("INDORE", "LINE-01", "VALVE_101_POS");
                                    assertThat(obs).isNotNull();
                                    assertThat(obs.value()).isEqualTo(77);
                                    assertThat(obs.quality()).isEqualTo("GOOD");
                                });
            } finally {
                probe.stop();
            }
        }
    }

    @Test
    @Tag("EDGE-SEC-M43-02")
    void manualDropIntoTrustedCertsAutoRecoversViaTrustWatch() throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-watch"), "urn:smart-factory:edge:watch");

        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(true)
                        .enableSign(false)
                        .allowAnonymous(true)
                        .trustClientCert(clientPki.certificate())
                        .start()) {
            OpcUaProperties properties =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
            OpcUaProperties.TagConfig counterTag = tag("VALVE_101_POS", server.counterNodeIdText());

            EdgeConfigProperties edgeConfig = new EdgeConfigProperties();
            edgeConfig.setConfigSyncEnabled(true);
            edgeConfig.setSiteId("INDORE");
            EdgeConfigSync configSync = mock(EdgeConfigSync.class);
            when(configSync.desiredOrNull())
                    .thenReturn(
                            new EdgeManifest(
                                    "INDORE", "ACTIVE", 1L, "hash-1", List.of(counterTag), "{}"));

            ActiveTagCatalog catalog = new ActiveTagCatalog();
            OpcUaLinkHealth linkHealth = new OpcUaLinkHealth();
            TagObservationStore observations = new TagObservationStore(catalog);
            OpcUaTrustStoreService trustStore = new OpcUaTrustStoreService(properties);
            MiloOpcUaSession session = new MiloOpcUaSession(properties);
            ScheduledExecutorService executor =
                    Executors.newSingleThreadScheduledExecutor(
                            r -> {
                                Thread t = new Thread(r, "opcua-sec-test-watch");
                                t.setDaemon(true);
                                return t;
                            });
            StoreAndForwardQueue queueWatch = mock(StoreAndForwardQueue.class);
            OpcUaDiagnosticsSink diagnosticsWatch = new OpcUaDiagnosticsSink(linkHealth, observations);
            OpcUaProbe probe =
                    new OpcUaProbe(
                            properties,
                            session,
                            queueWatch,
                            diagnosticsWatch,
                            new ReadingPipeline(diagnosticsWatch, queueWatch),
                            executor,
                            true,
                            new OpcUaProbe.SyncDeps(
                                    edgeConfig,
                                    configSync,
                                    catalog,
                                    new EdgeApplyState(),
                                    mock(CommandDispatcher.class)),
                            trustStore);
            try {
                probe.start();
                await().atMost(Duration.ofSeconds(10))
                        .untilAsserted(
                                () ->
                                        assertThat(probe.currentPhase())
                                                .isEqualTo(OpcUaProbe.Phase.SECURITY_REJECTED));

                // Drop server cert directly into trusted/certs without calling requestSecurityRetry().
                SecuredProbeTestServer.trustServerCertificate(
                        clientPki.pkiDir(), server.serverCertificate());

                await().atMost(Duration.ofSeconds(10))
                        .untilAsserted(
                                () ->
                                        assertThat(probe.currentPhase())
                                                .isEqualTo(OpcUaProbe.Phase.UP));
            } finally {
                probe.stop();
            }
        }
    }

    @Test
    @Tag("EDGE-SEC-M43-02")
    void untrustedClientCertRejectedByServerEntersSecurityRejectedWithClientCertRejected()
            throws Exception {
        ClientPki clientPki =
                SecuredProbeTestServer.generateClientPki(
                        tempDir.resolve("pki-untrusted-client"),
                        "urn:smart-factory:edge:untrusted-client");

        // Server does NOT trust the client cert, while client trusts the server cert.
        try (SecuredProbeTestServer server =
                SecuredProbeTestServer.builder()
                        .enableSignAndEncrypt(true)
                        .enableSign(false)
                        .allowAnonymous(true)
                        .start()) {
            SecuredProbeTestServer.trustServerCertificate(
                    clientPki.pkiDir(), server.serverCertificate());

            OpcUaProperties properties =
                    securedProperties(
                            server.endpointUrl(),
                            clientPki.pkiDir(),
                            OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256,
                            OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT,
                            OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
            OpcUaProperties.TagConfig counterTag = tag("VALVE_101_POS", server.counterNodeIdText());

            EdgeConfigProperties edgeConfig = new EdgeConfigProperties();
            edgeConfig.setConfigSyncEnabled(true);
            edgeConfig.setSiteId("INDORE");
            EdgeConfigSync configSync = mock(EdgeConfigSync.class);
            when(configSync.desiredOrNull())
                    .thenReturn(
                            new EdgeManifest(
                                    "INDORE", "ACTIVE", 1L, "hash-1", List.of(counterTag), "{}"));

            ActiveTagCatalog catalog = new ActiveTagCatalog();
            OpcUaLinkHealth linkHealth = new OpcUaLinkHealth();
            OpcUaTrustStoreService trustStore = new OpcUaTrustStoreService(properties);
            MiloOpcUaSession session = new MiloOpcUaSession(properties);
            ScheduledExecutorService executor =
                    Executors.newSingleThreadScheduledExecutor(
                            r -> {
                                Thread t = new Thread(r, "opcua-sec-test-client-rej");
                                t.setDaemon(true);
                                return t;
                            });
            StoreAndForwardQueue queueClientRej = mock(StoreAndForwardQueue.class);
            OpcUaDiagnosticsSink diagnosticsClientRej =
                    new OpcUaDiagnosticsSink(linkHealth, new TagObservationStore(catalog));
            OpcUaProbe probe =
                    new OpcUaProbe(
                            properties,
                            session,
                            queueClientRej,
                            diagnosticsClientRej,
                            new ReadingPipeline(diagnosticsClientRej, queueClientRej),
                            executor,
                            true,
                            new OpcUaProbe.SyncDeps(
                                    edgeConfig,
                                    configSync,
                                    catalog,
                                    new EdgeApplyState(),
                                    mock(CommandDispatcher.class)),
                            trustStore);
            try {
                probe.start();
                await().atMost(Duration.ofSeconds(10))
                        .untilAsserted(
                                () -> {
                                    assertThat(probe.currentPhase())
                                            .isEqualTo(OpcUaProbe.Phase.SECURITY_REJECTED);
                                    assertThat(linkHealth.snapshot().securityErrorCode())
                                            .isEqualTo(
                                                    OpcUaSecurityFailureCode.CLIENT_CERT_REJECTED
                                                            .name());
                                });
                assertThat(trustStore.snapshot().rejectedCertificates()).isEmpty();

                // Server operator trusts the edge client cert, then edge reconnects cleanly.
                server.trustClientCertificate(clientPki.certificate());
                probe.requestSecurityRetry();
                await().atMost(Duration.ofSeconds(10))
                        .untilAsserted(
                                () ->
                                        assertThat(probe.currentPhase())
                                                .isEqualTo(OpcUaProbe.Phase.UP));
            } finally {
                probe.stop();
            }
        }
    }

    private static void assertReadAndChangeFlow(
            SecuredProbeTestServer server, OpcUaProperties properties) {
        List<TagReading> readings = new CopyOnWriteArrayList<>();
        MiloOpcUaSession session = new MiloOpcUaSession(properties);
        try {
            session.start(properties.getTags(), readings::add, gen -> {});

            await().atMost(Duration.ofSeconds(5))
                    .untilAsserted(
                            () ->
                                    assertThat(readings)
                                            .anyMatch(
                                                    r ->
                                                            TagReading.EVENT_READ.equals(r.event())
                                                                    && "VALVE_101_POS"
                                                                            .equals(r.tagCode())
                                                                    && "GOOD".equals(r.quality())));

            server.setCounter(99);
            await().atMost(Duration.ofSeconds(5))
                    .untilAsserted(
                            () ->
                                    assertThat(readings)
                                            .anyMatch(
                                                    r ->
                                                            TagReading.EVENT_CHANGE.equals(
                                                                            r.event())
                                                                    && Integer.valueOf(99)
                                                                            .equals(r.value())
                                                                    && "GOOD".equals(r.quality())));
        } finally {
            session.close();
        }
    }

    private static OpcUaProperties securedProperties(
            String endpointUrl, Path pkiDir, String policy, String mode, String identity) {
        OpcUaProperties properties = new OpcUaProperties();
        properties.setEndpointUrl(endpointUrl);
        properties.setRequestTimeoutMs(5_000);
        properties.setPublishingIntervalMs(100);
        properties.setMonitoredItemQueueSize(10);
        properties.getSecurity().setPolicy(policy);
        properties.getSecurity().setMode(mode);
        properties.getSecurity().setIdentity(identity);
        properties.getSecurity().setPkiDir(pkiDir.toString());
        return properties;
    }

    private static OpcUaProperties.TagConfig tag(String tagCode, String nodeId) {
        OpcUaProperties.TagConfig tag = new OpcUaProperties.TagConfig();
        tag.setSiteId("INDORE");
        tag.setLineId("LINE-01");
        tag.setTagCode(tagCode);
        tag.setNodeId(nodeId);
        tag.setDeadband(0.0);
        tag.setWritable(true);
        return tag;
    }
}
