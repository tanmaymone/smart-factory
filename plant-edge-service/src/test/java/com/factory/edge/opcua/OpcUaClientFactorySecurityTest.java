package com.factory.edge.opcua;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.List;
import org.eclipse.milo.opcua.stack.core.security.SecurityPolicy;
import org.eclipse.milo.opcua.stack.core.transport.TransportProfile;
import org.eclipse.milo.opcua.stack.core.types.builtin.ByteString;
import org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.Unsigned;
import org.eclipse.milo.opcua.stack.core.types.enumerated.MessageSecurityMode;
import org.eclipse.milo.opcua.stack.core.types.enumerated.UserTokenType;
import org.eclipse.milo.opcua.stack.core.types.structured.EndpointDescription;
import org.eclipse.milo.opcua.stack.core.types.structured.UserTokenPolicy;
import org.eclipse.milo.opcua.stack.core.util.SelfSignedCertificateBuilder;
import org.eclipse.milo.opcua.stack.core.util.SelfSignedCertificateGenerator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("EDGE-SEC")
class OpcUaClientFactorySecurityTest {

    @TempDir
    Path tempDir;

    @Test
    void noneSelectedOnlyWhenConfigured() {
        OpcUaProperties.SecurityConfig security = new OpcUaProperties.SecurityConfig();
        security.setPolicy("None");
        security.setIdentity("anonymous");

        EndpointDescription none =
                endpoint(SecurityPolicy.None.getUri(), MessageSecurityMode.None);
        EndpointDescription secure =
                endpoint(SecurityPolicy.Basic256Sha256.getUri(), MessageSecurityMode.SignAndEncrypt);

        EndpointDescription selected =
                OpcUaClientFactory.selectEndpoint(List.of(secure, none), "opc.tcp://x", security);
        assertThat(selected.getSecurityPolicyUri()).isEqualTo(SecurityPolicy.None.getUri());
        assertThat(selected.getSecurityMode()).isEqualTo(MessageSecurityMode.None);
    }

    @Test
    void basic256SelectsSignAndEncryptAndDoesNotFallBackToNone() {
        OpcUaProperties.SecurityConfig security = new OpcUaProperties.SecurityConfig();
        security.setPolicy("Basic256Sha256");
        security.setIdentity("anonymous");

        EndpointDescription none =
                endpoint(SecurityPolicy.None.getUri(), MessageSecurityMode.None);
        EndpointDescription secure =
                endpoint(SecurityPolicy.Basic256Sha256.getUri(), MessageSecurityMode.SignAndEncrypt);

        EndpointDescription selected =
                OpcUaClientFactory.selectEndpoint(List.of(none, secure), "opc.tcp://x", security);
        assertThat(selected.getSecurityPolicyUri())
                .isEqualTo(SecurityPolicy.Basic256Sha256.getUri());
        assertThat(selected.getSecurityMode()).isEqualTo(MessageSecurityMode.SignAndEncrypt);

        assertThatThrownBy(
                        () ->
                                OpcUaClientFactory.selectEndpoint(
                                        List.of(none), "opc.tcp://x", security))
                .isInstanceOf(OpcUaProbeException.class)
                .hasMessageContaining("Basic256Sha256");
    }

    @Test
    void emptyTrustDirAllowedOnCommissioningWithValidKeypair() throws Exception {
        Path pki = tempDir.resolve("pki");
        Files.createDirectories(pki.resolve("own"));
        Files.createDirectories(pki.resolve("trusted").resolve("certs"));

        KeyPair keyPair = SelfSignedCertificateGenerator.generateRsaKeyPair(2048);
        X509Certificate cert =
                new SelfSignedCertificateBuilder(keyPair)
                        .setCommonName("Plant Edge Test Client")
                        .setApplicationUri("urn:smart-factory:plant-edge-test")
                        .addDnsName("localhost")
                        .addIpAddress("127.0.0.1")
                        .build();
        Files.write(pki.resolve("own").resolve("cert.der"), cert.getEncoded());
        String pem =
                "-----BEGIN PRIVATE KEY-----\n"
                        + Base64.getMimeEncoder(64, new byte[] {'\n'})
                                .encodeToString(keyPair.getPrivate().getEncoded())
                        + "\n-----END PRIVATE KEY-----\n";
        Files.writeString(pki.resolve("own").resolve("private-key.pem"), pem);

        OpcUaPkiMaterial.Loaded loaded = OpcUaPkiMaterial.load(pki.toString());
        try {
            assertThat(loaded.certificate()).isEqualTo(cert);
            assertThat(loaded.keyPair().getPrivate()).isEqualTo(keyPair.getPrivate());
            assertThat(loaded.validator()).isNotNull();
            assertThat(loaded.applicationUri()).isEqualTo("urn:smart-factory:plant-edge-test");
            assertThat(Files.isDirectory(pki.resolve("rejected"))).isTrue();
        } finally {
            if (loaded.trustListCloseable() != null) {
                loaded.trustListCloseable().close();
            }
        }
    }

    @Test
    void missingPkiDirFailsFastAsIllegalState() {
        assertThatThrownBy(() -> OpcUaPkiMaterial.load(tempDir.resolve("missing").toString()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("readable directory");
    }

    private static EndpointDescription endpoint(String policyUri, MessageSecurityMode mode) {
        UserTokenPolicy anonymous =
                new UserTokenPolicy("anonymous", UserTokenType.Anonymous, null, null, null);
        return new EndpointDescription(
                "opc.tcp://127.0.0.1:4840",
                null,
                ByteString.NULL_VALUE,
                mode,
                policyUri,
                new UserTokenPolicy[] {anonymous},
                TransportProfile.TCP_UASC_UABINARY.getUri(),
                Unsigned.ubyte(0));
    }
}
