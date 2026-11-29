package com.factory.edge.opcua;

import static org.eclipse.milo.opcua.sdk.server.OpcUaServerConfig.USER_TOKEN_POLICY_ANONYMOUS;
import static org.eclipse.milo.opcua.sdk.server.OpcUaServerConfig.USER_TOKEN_POLICY_USERNAME;
import static org.eclipse.milo.opcua.sdk.server.OpcUaServerConfig.USER_TOKEN_POLICY_X509;

import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.eclipse.milo.opcua.sdk.core.AccessLevel;
import org.eclipse.milo.opcua.sdk.core.Reference;
import org.eclipse.milo.opcua.sdk.server.EndpointConfig;
import org.eclipse.milo.opcua.sdk.server.ManagedNamespaceWithLifecycle;
import org.eclipse.milo.opcua.sdk.server.OpcUaServer;
import org.eclipse.milo.opcua.sdk.server.OpcUaServerConfig;
import org.eclipse.milo.opcua.sdk.server.identity.AnonymousIdentityValidator;
import org.eclipse.milo.opcua.sdk.server.identity.CompositeValidator;
import org.eclipse.milo.opcua.sdk.server.identity.IdentityValidator;
import org.eclipse.milo.opcua.sdk.server.identity.UsernameIdentityValidator;
import org.eclipse.milo.opcua.sdk.server.identity.X509IdentityValidator;
import org.eclipse.milo.opcua.sdk.server.items.DataItem;
import org.eclipse.milo.opcua.sdk.server.items.MonitoredItem;
import org.eclipse.milo.opcua.sdk.server.nodes.UaFolderNode;
import org.eclipse.milo.opcua.sdk.server.nodes.UaVariableNode;
import org.eclipse.milo.opcua.sdk.server.util.SubscriptionModel;
import org.eclipse.milo.opcua.stack.core.NodeIds;
import org.eclipse.milo.opcua.stack.core.security.DefaultApplicationGroup;
import org.eclipse.milo.opcua.stack.core.security.DefaultCertificateManager;
import org.eclipse.milo.opcua.stack.core.security.DefaultServerCertificateValidator;
import org.eclipse.milo.opcua.stack.core.security.MemoryCertificateQuarantine;
import org.eclipse.milo.opcua.stack.core.security.MemoryCertificateStore;
import org.eclipse.milo.opcua.stack.core.security.MemoryTrustListManager;
import org.eclipse.milo.opcua.stack.core.security.RsaSha256CertificateFactory;
import org.eclipse.milo.opcua.stack.core.security.SecurityPolicy;
import org.eclipse.milo.opcua.stack.core.transport.TransportProfile;
import org.eclipse.milo.opcua.stack.core.types.builtin.DataValue;
import org.eclipse.milo.opcua.stack.core.types.builtin.DateTime;
import org.eclipse.milo.opcua.stack.core.types.builtin.LocalizedText;
import org.eclipse.milo.opcua.stack.core.types.builtin.NodeId;
import org.eclipse.milo.opcua.stack.core.types.builtin.StatusCode;
import org.eclipse.milo.opcua.stack.core.types.builtin.Variant;
import org.eclipse.milo.opcua.stack.core.types.enumerated.MessageSecurityMode;
import org.eclipse.milo.opcua.stack.core.types.enumerated.UserTokenType;
import org.eclipse.milo.opcua.stack.core.types.structured.UserTokenPolicy;
import org.eclipse.milo.opcua.stack.core.util.SelfSignedCertificateBuilder;
import org.eclipse.milo.opcua.stack.core.util.SelfSignedCertificateGenerator;
import org.eclipse.milo.opcua.stack.transport.server.tcp.OpcTcpServerTransport;
import org.eclipse.milo.opcua.stack.transport.server.tcp.OpcTcpServerTransportConfig;

/**
 * Embedded Milo 1.1.8 OPC UA server exposing Basic256Sha256 Sign / SignAndEncrypt endpoints,
 * optional username/x509 authentication, and explicit client-certificate trust for M4.3 tests.
 */
public final class SecuredProbeTestServer implements AutoCloseable {

    public static final String NAMESPACE_URI = "urn:factory:edge:secured-probe-test";
    private static final String APPLICATION_URI = "urn:factory:edge:secured-probe-test-server";

    private static final UserTokenPolicy USER_TOKEN_POLICY_USERNAME_NONE =
            new UserTokenPolicy(
                    "username-plaintext",
                    UserTokenType.UserName,
                    null,
                    null,
                    SecurityPolicy.None.getUri());

    public record ClientPki(Path pkiDir, KeyPair keyPair, X509Certificate certificate) {}

    public record UserIdentityFiles(Path certPath, Path keyPath, X509Certificate certificate) {}

    private final OpcUaServer server;
    private final ProbeNamespace namespace;
    private final MemoryTrustListManager trustListManager;
    private final X509Certificate serverCertificate;
    private final String endpointUrl;
    private final String counterNodeIdText;
    private final String doubleNodeIdText;
    private final String readOnlyNodeIdText;

    private SecuredProbeTestServer(Builder builder) throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }

        KeyPair serverKeyPair = SelfSignedCertificateGenerator.generateRsaKeyPair(2048);
        this.serverCertificate =
                new SelfSignedCertificateBuilder(serverKeyPair)
                        .setCommonName("Plant Edge Secured Probe Test Server")
                        .setApplicationUri(APPLICATION_URI)
                        .addDnsName("localhost")
                        .addIpAddress("127.0.0.1")
                        .build();

        this.trustListManager = new MemoryTrustListManager();
        for (X509Certificate trustedClient : builder.trustedClientCerts) {
            trustListManager.addTrustedCertificate(trustedClient);
        }

        MemoryCertificateStore certificateStore = new MemoryCertificateStore();
        RsaSha256CertificateFactory certificateFactory =
                new RsaSha256CertificateFactory() {
                    @Override
                    protected KeyPair createRsaSha256KeyPair() {
                        return serverKeyPair;
                    }

                    @Override
                    protected X509Certificate[] createRsaSha256CertificateChain(KeyPair keyPair) {
                        return new X509Certificate[] {serverCertificate};
                    }
                };
        DefaultServerCertificateValidator certificateValidator =
                new DefaultServerCertificateValidator(
                        trustListManager, new MemoryCertificateQuarantine());
        DefaultApplicationGroup applicationGroup =
                DefaultApplicationGroup.createAndInitialize(
                        trustListManager,
                        certificateStore,
                        certificateFactory,
                        certificateValidator);
        DefaultCertificateManager certificateManager =
                new DefaultCertificateManager(new MemoryCertificateQuarantine(), applicationGroup);

        List<UserTokenPolicy> tokenPolicies = new ArrayList<>();
        List<IdentityValidator> validators = new ArrayList<>();
        if (builder.allowAnonymous) {
            tokenPolicies.add(USER_TOKEN_POLICY_ANONYMOUS);
            validators.add(AnonymousIdentityValidator.INSTANCE);
        }
        if (builder.username != null) {
            tokenPolicies.add(
                    builder.plaintextUsernamePolicy
                            ? USER_TOKEN_POLICY_USERNAME_NONE
                            : USER_TOKEN_POLICY_USERNAME);
            String expectedUser = builder.username;
            String expectedPass = builder.password;
            validators.add(
                    new UsernameIdentityValidator(
                            challenge ->
                                    expectedUser.equals(challenge.getUsername())
                                            && expectedPass.equals(challenge.getPassword())));
        }
        if (!builder.trustedUserCerts.isEmpty() || builder.enableX509) {
            tokenPolicies.add(USER_TOKEN_POLICY_X509);
            Set<X509Certificate> allowedUsers = Set.copyOf(builder.trustedUserCerts);
            validators.add(new X509IdentityValidator(allowedUsers::contains));
        }
        if (tokenPolicies.isEmpty()) {
            tokenPolicies.add(USER_TOKEN_POLICY_ANONYMOUS);
            validators.add(AnonymousIdentityValidator.INSTANCE);
        }

        Set<EndpointConfig> endpoints = new LinkedHashSet<>();
        if (builder.enableSignAndEncrypt) {
            endpoints.add(
                    buildEndpoint(
                            port,
                            SecurityPolicy.Basic256Sha256,
                            MessageSecurityMode.SignAndEncrypt,
                            serverCertificate,
                            tokenPolicies));
        }
        if (builder.enableSign) {
            endpoints.add(
                    buildEndpoint(
                            port,
                            SecurityPolicy.Basic256Sha256,
                            MessageSecurityMode.Sign,
                            serverCertificate,
                            tokenPolicies));
        }
        if (builder.enableNone) {
            endpoints.add(
                    buildEndpoint(
                            port,
                            SecurityPolicy.None,
                            MessageSecurityMode.None,
                            null,
                            List.of(USER_TOKEN_POLICY_ANONYMOUS)));
        }

        OpcUaServerConfig config =
                OpcUaServerConfig.builder()
                        .setApplicationUri(APPLICATION_URI)
                        .setApplicationName(
                                LocalizedText.english("Plant Edge Secured Probe Test Server"))
                        .setProductUri("urn:factory:edge:secured-probe-test")
                        .setCertificateManager(certificateManager)
                        .setIdentityValidator(new CompositeValidator(validators))
                        .setEndpoints(endpoints)
                        .build();

        this.server =
                new OpcUaServer(
                        config,
                        profile ->
                                new OpcTcpServerTransport(
                                        OpcTcpServerTransportConfig.newBuilder().build()));

        this.namespace = new ProbeNamespace(server);
        this.namespace.startup();
        this.server.startup().get(10, TimeUnit.SECONDS);

        this.endpointUrl = "opc.tcp://127.0.0.1:" + port + "/probe-secure";
        this.counterNodeIdText = nsu(namespace.counterNodeId());
        this.doubleNodeIdText = nsu(namespace.doubleNodeId());
        this.readOnlyNodeIdText = nsu(namespace.readOnlyNodeId());
    }

    public static Builder builder() {
        return new Builder();
    }

    public String endpointUrl() {
        return endpointUrl;
    }

    public String namespaceUri() {
        return NAMESPACE_URI;
    }

    public String counterNodeIdText() {
        return counterNodeIdText;
    }

    public String doubleNodeIdText() {
        return doubleNodeIdText;
    }

    public String readOnlyNodeIdText() {
        return readOnlyNodeIdText;
    }

    public X509Certificate serverCertificate() {
        return serverCertificate;
    }

    public String serverCertThumbprintSha256() {
        return CertificateMetadata.thumbprintSha256(serverCertificate);
    }

    public void trustClientCertificate(X509Certificate cert) {
        trustListManager.addTrustedCertificate(cert);
    }

    public void setCounter(int value) {
        namespace.setCounter(value);
    }

    @Override
    public void close() throws Exception {
        try {
            namespace.shutdown();
        } finally {
            try {
                server.shutdown().get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (ExecutionException | TimeoutException e) {
                throw new IllegalStateException("Secured probe test server shutdown failed", e);
            }
        }
    }

    public static ClientPki generateClientPki(Path pkiDir, String applicationUri) throws Exception {
        Files.createDirectories(pkiDir.resolve("own"));
        Files.createDirectories(pkiDir.resolve("trusted").resolve("certs"));
        Files.createDirectories(pkiDir.resolve("rejected"));

        KeyPair keyPair = SelfSignedCertificateGenerator.generateRsaKeyPair(2048);
        X509Certificate cert =
                new SelfSignedCertificateBuilder(keyPair)
                        .setCommonName("Plant Edge Test Client")
                        .setApplicationUri(applicationUri)
                        .addDnsName("localhost")
                        .addIpAddress("127.0.0.1")
                        .build();
        Files.write(pkiDir.resolve("own").resolve("cert.der"), cert.getEncoded());
        Files.writeString(pkiDir.resolve("own").resolve("private-key.pem"), toPkcs8Pem(keyPair));
        return new ClientPki(pkiDir, keyPair, cert);
    }

    public static UserIdentityFiles generateUserIdentity(Path dir, String commonName)
            throws Exception {
        Files.createDirectories(dir);
        KeyPair keyPair = SelfSignedCertificateGenerator.generateRsaKeyPair(2048);
        X509Certificate cert =
                new SelfSignedCertificateBuilder(keyPair)
                        .setCommonName(commonName)
                        .setApplicationUri("urn:smart-factory:user:" + commonName.toLowerCase(Locale.ROOT))
                        .addDnsName("localhost")
                        .addIpAddress("127.0.0.1")
                        .build();
        Path certPath = dir.resolve(commonName + ".der");
        Path keyPath = dir.resolve(commonName + ".pem");
        Files.write(certPath, cert.getEncoded());
        Files.writeString(keyPath, toPkcs8Pem(keyPair));
        return new UserIdentityFiles(certPath, keyPath, cert);
    }

    public static Path trustServerCertificate(Path pkiDir, X509Certificate serverCert)
            throws Exception {
        Path trustedCerts = pkiDir.resolve("trusted").resolve("certs");
        Files.createDirectories(trustedCerts);
        String sha256 = CertificateMetadata.thumbprintSha256(serverCert);
        Path target = trustedCerts.resolve(sha256 + ".der");
        Files.write(target, serverCert.getEncoded());
        return target;
    }

    private static String toPkcs8Pem(KeyPair keyPair) {
        return "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, new byte[] {'\n'})
                        .encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
    }

    private static EndpointConfig buildEndpoint(
            int port,
            SecurityPolicy policy,
            MessageSecurityMode mode,
            X509Certificate certificate,
            List<UserTokenPolicy> tokenPolicies) {
        EndpointConfig.Builder builder =
                EndpointConfig.newBuilder()
                        .setBindAddress("127.0.0.1")
                        .setHostname("127.0.0.1")
                        .setBindPort(port)
                        .setPath("/probe-secure")
                        .setSecurityPolicy(policy)
                        .setSecurityMode(mode)
                        .setTransportProfile(TransportProfile.TCP_UASC_UABINARY);
        if (certificate != null) {
            builder.setCertificate(certificate);
        }
        tokenPolicies.forEach(builder::addTokenPolicy);
        return builder.build();
    }

    private static String nsu(NodeId nodeId) {
        Object id = nodeId.getIdentifier();
        if (id instanceof Number n) {
            return "nsu=" + NAMESPACE_URI + ";i=" + n.intValue();
        }
        return "nsu=" + NAMESPACE_URI + ";s=" + id;
    }

    public static final class Builder {
        private boolean enableSignAndEncrypt = true;
        private boolean enableSign = true;
        private boolean enableNone = false;
        private boolean allowAnonymous = true;
        private String username;
        private String password;
        private boolean plaintextUsernamePolicy = false;
        private boolean enableX509 = false;
        private final List<X509Certificate> trustedClientCerts = new ArrayList<>();
        private final List<X509Certificate> trustedUserCerts = new ArrayList<>();

        public Builder enableSignAndEncrypt(boolean enabled) {
            this.enableSignAndEncrypt = enabled;
            return this;
        }

        public Builder enableSign(boolean enabled) {
            this.enableSign = enabled;
            return this;
        }

        public Builder enableNone(boolean enabled) {
            this.enableNone = enabled;
            return this;
        }

        public Builder allowAnonymous(boolean allow) {
            this.allowAnonymous = allow;
            return this;
        }

        public Builder username(String username, String password) {
            this.username = username;
            this.password = password;
            return this;
        }

        public Builder plaintextUsernamePolicy(boolean enabled) {
            this.plaintextUsernamePolicy = enabled;
            return this;
        }

        public Builder enableX509(boolean enabled) {
            this.enableX509 = enabled;
            return this;
        }

        public Builder trustClientCert(X509Certificate cert) {
            this.trustedClientCerts.add(cert);
            return this;
        }

        public Builder trustUserCert(X509Certificate cert) {
            this.enableX509 = true;
            this.trustedUserCerts.add(cert);
            return this;
        }

        public SecuredProbeTestServer start() throws Exception {
            return new SecuredProbeTestServer(this);
        }
    }

    private static final class ProbeNamespace extends ManagedNamespaceWithLifecycle {

        private final SubscriptionModel subscriptionModel;
        private final AtomicReference<UaVariableNode> counterNode = new AtomicReference<>();
        private final AtomicReference<UaVariableNode> doubleNode = new AtomicReference<>();
        private final AtomicReference<UaVariableNode> readOnlyNode = new AtomicReference<>();

        ProbeNamespace(OpcUaServer server) {
            super(server, NAMESPACE_URI);
            subscriptionModel = new SubscriptionModel(server, this);
            getLifecycleManager().addLifecycle(subscriptionModel);
            getLifecycleManager().addStartupTask(this::createNodes);
        }

        NodeId counterNodeId() {
            return counterNode.get().getNodeId();
        }

        NodeId doubleNodeId() {
            return doubleNode.get().getNodeId();
        }

        NodeId readOnlyNodeId() {
            return readOnlyNode.get().getNodeId();
        }

        void setCounter(int value) {
            UaVariableNode node = counterNode.get();
            node.setValue(
                    new DataValue(
                            new Variant(value), StatusCode.GOOD, DateTime.now(), DateTime.now()));
        }

        private void createNodes() {
            UaFolderNode folder =
                    new UaFolderNode(
                            getNodeContext(),
                            newNodeId("Probe"),
                            newQualifiedName("Probe"),
                            LocalizedText.english("Probe"));
            getNodeManager().addNode(folder);
            folder.addReference(
                    new Reference(
                            folder.getNodeId(),
                            NodeIds.Organizes,
                            NodeIds.ObjectsFolder.expanded(),
                            false));

            UaVariableNode counter =
                    new UaVariableNode.UaVariableNodeBuilder(getNodeContext())
                            .setNodeId(newNodeId(1001))
                            .setBrowseName(newQualifiedName("Counter"))
                            .setDisplayName(LocalizedText.english("Counter"))
                            .setDataType(NodeIds.Int32)
                            .setTypeDefinition(NodeIds.BaseDataVariableType)
                            .setAccessLevel(AccessLevel.READ_WRITE)
                            .setUserAccessLevel(AccessLevel.READ_WRITE)
                            .setValue(new DataValue(new Variant(1)))
                            .build();
            getNodeManager().addNode(counter);
            folder.addOrganizes(counter);
            counterNode.set(counter);

            UaVariableNode dbl =
                    new UaVariableNode.UaVariableNodeBuilder(getNodeContext())
                            .setNodeId(newNodeId(1002))
                            .setBrowseName(newQualifiedName("Setpoint"))
                            .setDisplayName(LocalizedText.english("Setpoint"))
                            .setDataType(NodeIds.Double)
                            .setTypeDefinition(NodeIds.BaseDataVariableType)
                            .setAccessLevel(AccessLevel.READ_WRITE)
                            .setUserAccessLevel(AccessLevel.READ_WRITE)
                            .setValue(new DataValue(new Variant(12.5d)))
                            .build();
            getNodeManager().addNode(dbl);
            folder.addOrganizes(dbl);
            doubleNode.set(dbl);

            UaVariableNode readOnly =
                    new UaVariableNode.UaVariableNodeBuilder(getNodeContext())
                            .setNodeId(newNodeId(1003))
                            .setBrowseName(newQualifiedName("ReadOnly"))
                            .setDisplayName(LocalizedText.english("ReadOnly"))
                            .setDataType(NodeIds.Double)
                            .setTypeDefinition(NodeIds.BaseDataVariableType)
                            .setAccessLevel(AccessLevel.READ_ONLY)
                            .setUserAccessLevel(AccessLevel.READ_ONLY)
                            .setValue(new DataValue(new Variant(1.0d)))
                            .build();
            getNodeManager().addNode(readOnly);
            folder.addOrganizes(readOnly);
            readOnlyNode.set(readOnly);
        }

        @Override
        public void onDataItemsCreated(List<DataItem> dataItems) {
            subscriptionModel.onDataItemsCreated(dataItems);
        }

        @Override
        public void onDataItemsModified(List<DataItem> dataItems) {
            subscriptionModel.onDataItemsModified(dataItems);
        }

        @Override
        public void onDataItemsDeleted(List<DataItem> dataItems) {
            subscriptionModel.onDataItemsDeleted(dataItems);
        }

        @Override
        public void onMonitoringModeChanged(List<MonitoredItem> monitoredItems) {
            subscriptionModel.onMonitoringModeChanged(monitoredItems);
        }
    }
}
