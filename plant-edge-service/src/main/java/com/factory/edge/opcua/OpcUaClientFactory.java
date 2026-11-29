package com.factory.edge.opcua;

import static java.util.Objects.requireNonNullElse;
import static org.eclipse.milo.opcua.stack.core.types.builtin.unsigned.Unsigned.uint;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import org.eclipse.milo.opcua.sdk.client.DiscoveryClient;
import org.eclipse.milo.opcua.sdk.client.OpcUaClient;
import org.eclipse.milo.opcua.sdk.client.OpcUaClientConfig;
import org.eclipse.milo.opcua.sdk.client.OpcUaClientConfigBuilder;
import org.eclipse.milo.opcua.sdk.client.identity.IdentityProvider;
import org.eclipse.milo.opcua.stack.core.security.SecurityPolicy;
import org.eclipse.milo.opcua.stack.core.types.enumerated.MessageSecurityMode;
import org.eclipse.milo.opcua.stack.core.types.enumerated.UserTokenType;
import org.eclipse.milo.opcua.stack.core.types.structured.EndpointDescription;
import org.eclipse.milo.opcua.stack.core.types.structured.UserTokenPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Discovers and selects the endpoint from {@code app.opcua.security.*}, rewrites host/port, and
 * builds one client. None + Anonymous only when configured; secured modes require PKI before discovery.
 */
final class OpcUaClientFactory {

    private static final Logger log = LoggerFactory.getLogger(OpcUaClientFactory.class);

    static final String PROBE_NONE = "None";
    static final String PROBE_SIGN = "Sign";
    static final String PROBE_SIGN_AND_ENCRYPT = "SignAndEncrypt";

    record ClientHandle(OpcUaClient client, AutoCloseable trustListCloseable, CapturingCertificateValidator validator) {

        OpcUaClientLease toLease() {
            return new OpcUaClientLease(client, trustListCloseable, validator);
        }
    }

    private OpcUaClientFactory() {}

    static ClientHandle create(OpcUaProperties properties) {
        OpcUaProperties.SecurityConfig security = properties.getSecurity();
        security.validate();

        OpcUaPkiMaterial.Loaded pki = null;
        if (security.requiresPki()) {
            pki = OpcUaPkiMaterial.load(security, true);
        } else if (!security.isNonePolicy() || !security.isAnonymous()) {
            throw new IllegalStateException(
                    "app.opcua.security.policy/identity combination is not supported");
        }

        String configuredUrl = properties.getEndpointUrl();
        long timeoutMs = properties.getRequestTimeoutMs();
        EndpointDescription rewritten = discoverAndRewrite(configuredUrl, timeoutMs, security);
        return buildClient(rewritten, configuredUrl, pki, security, timeoutMs);
    }

  /**
     * Onboarding-probe overload. Uses edge-local {@code app.opcua.security.*} identity and PKI; request
     * {@code securityMode} selects None / Sign / SignAndEncrypt only.
     */
    static ClientHandle createForProbe(
            EndpointDescription rewritten,
            String canonicalDialUrl,
            String securityMode,
            OpcUaProperties properties,
            long timeoutMs) {
        OpcUaProperties.SecurityConfig security = properties.getSecurity();
        OpcUaPkiMaterial.Loaded pki = null;
        if (PROBE_SIGN_AND_ENCRYPT.equals(securityMode) || PROBE_SIGN.equals(securityMode)) {
            security.validate();
            pki = OpcUaPkiMaterial.load(security, true);
        } else if (!PROBE_NONE.equals(securityMode)) {
            throw new IllegalStateException("Unsupported probe securityMode=" + securityMode);
        }
        OpcUaProperties.SecurityConfig probeSecurity = probeSecurityOverlay(security, securityMode);
        return buildClient(rewritten, canonicalDialUrl, pki, probeSecurity, timeoutMs);
    }

    static EndpointDescription discoverAndRewriteForProbe(
            String canonicalDialUrl, String securityMode, OpcUaProperties properties, long timeoutMs)
            throws Exception {
        List<EndpointDescription> endpoints =
                DiscoveryClient.getEndpoints(
                                canonicalDialUrl,
                                builder -> {
                                    builder.setConnectTimeout(uint(timeoutArg(timeoutMs)));
                                    builder.setAcknowledgeTimeout(uint(timeoutArg(timeoutMs)));
                                })
                        .get();
        OpcUaProperties.SecurityConfig overlay = probeSecurityOverlay(properties.getSecurity(), securityMode);
        EndpointDescription selected = selectEndpoint(endpoints, canonicalDialUrl, overlay);
        EndpointDescription rewritten = EndpointRewriter.rewrite(selected, canonicalDialUrl);
        log.info(
                "OPC UA probe endpoints configured={} advertised={} rewritten={} mode={}",
                canonicalDialUrl,
                selected.getEndpointUrl(),
                rewritten.getEndpointUrl(),
                securityMode);
        return rewritten;
    }

    /** Null when secured mode can be attempted. Checked after tryLock, before DNS and TCP. */
    static String probePkiFailure(OpcUaProperties properties, String securityMode) {
        if (PROBE_NONE.equals(securityMode)) {
            return null;
        }
        if (!PROBE_SIGN.equals(securityMode) && !PROBE_SIGN_AND_ENCRYPT.equals(securityMode)) {
            return "Unsupported probe securityMode=" + securityMode;
        }
        OpcUaProperties.SecurityConfig security = properties.getSecurity();
        try {
            security.validate();
        } catch (RuntimeException e) {
            return e.getMessage();
        }
        String pkiDir = security.getPkiDir();
        if (pkiDir == null || pkiDir.isBlank()) {
            return "app.opcua.security.pki-dir is required for " + securityMode;
        }
        try {
            Path path = Path.of(pkiDir).toAbsolutePath().normalize();
            if (!Files.isDirectory(path) || !Files.isReadable(path)) {
                return "app.opcua.security.pki-dir must be a readable directory: " + path;
            }
            return null;
        } catch (InvalidPathException e) {
            return "app.opcua.security.pki-dir is not a usable path: " + pkiDir;
        }
    }

    static void connect(ClientHandle handle, OpcUaProperties properties) {
        OpcUaClient client = handle.client();
        CapturingCertificateValidator validator = handle.validator();
        OpcUaProperties.SecurityConfig security = properties.getSecurity();
        String configuredUrl = properties.getEndpointUrl();
        long timeoutMs = properties.getRequestTimeoutMs();
        try {
            client.connectAsync().get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new OpcUaUnavailableException(
                    "OPC UA connect timed out after " + timeoutMs + "ms for " + configuredUrl, e);
        } catch (ExecutionException e) {
            throw OpcUaConnectClassifier.classifyConnectFailure(e, validator, security);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OpcUaProbeException("OPC UA connect interrupted for " + configuredUrl, e);
        }
    }

    static EndpointDescription selectEndpoint(
            List<EndpointDescription> endpoints,
            String configuredUrl,
            OpcUaProperties.SecurityConfig security) {
        if (security.isNonePolicy()) {
            return selectAnonymousNone(endpoints, configuredUrl);
        }
        SecurityPolicy policy = resolvePolicy(security.getPolicy());
        MessageSecurityMode mode = resolveMessageMode(security);
        return endpoints.stream()
                .filter(e -> policy.getUri().equals(e.getSecurityPolicyUri()))
                .filter(e -> e.getSecurityMode() == mode)
                .filter(e -> allowsIdentity(e, security))
                .findFirst()
                .orElseThrow(
                        () ->
                                new OpcUaSecurityException(
                                        OpcUaSecurityFailureCode.POLICY_MISMATCH,
                                        "No "
                                                + security.getPolicy()
                                                + " "
                                                + security.getMode()
                                                + " + "
                                                + security.getIdentity()
                                                + " endpoint at "
                                                + configuredUrl
                                                + "; discovered policies="
                                                + policies(endpoints)));
    }

    private static OpcUaProperties.SecurityConfig probeSecurityOverlay(
            OpcUaProperties.SecurityConfig base, String probeMode) {
        OpcUaProperties.SecurityConfig overlay = new OpcUaProperties.SecurityConfig();
        if (PROBE_NONE.equals(probeMode)) {
            overlay.setPolicy(OpcUaProperties.SecurityConfig.POLICY_NONE);
            overlay.setMode(OpcUaProperties.SecurityConfig.MODE_NONE);
            overlay.setIdentity(OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
            return overlay;
        }
        overlay.setPolicy(
                base.isNonePolicy()
                        ? OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256
                        : base.getPolicy());
        overlay.setMode(probeMode);
        overlay.setIdentity(base.getIdentity());
        overlay.setPkiDir(base.getPkiDir());
        overlay.setApplicationUri(base.getApplicationUri());
        overlay.setUsername(base.getUsername());
        overlay.setPassword(base.getPassword());
        overlay.setPasswordFile(base.getPasswordFile());
        overlay.setUserCertPath(base.getUserCertPath());
        overlay.setUserKeyPath(base.getUserKeyPath());
        overlay.setMaxRejectedCerts(base.getMaxRejectedCerts());
        return overlay;
    }

    private static ClientHandle buildClient(
            EndpointDescription rewritten,
            String configuredUrl,
            OpcUaPkiMaterial.Loaded pki,
            OpcUaProperties.SecurityConfig security,
            long timeoutMs) {
        IdentityProvider identityProvider;
        try {
            identityProvider = OpcUaPkiMaterial.loadUserIdentity(security);
        } catch (RuntimeException e) {
            closeQuietly(pki);
            throw e;
        }
        try {
            OpcUaClientConfigBuilder builder =
                    OpcUaClientConfig.builder()
                            .setEndpoint(rewritten)
                            .setIdentityProvider(identityProvider)
                            .setRequestTimeout(uint(timeoutArg(timeoutMs)));
            if (pki != null) {
                builder.setApplicationUri(pki.applicationUri())
                        .setKeyPair(pki.keyPair())
                        .setCertificate(pki.certificate())
                        .setCertificateChain(
                                new java.security.cert.X509Certificate[] {pki.certificate()})
                        .setCertificateValidator(pki.validator());
            }
            OpcUaClient client =
                    OpcUaClient.create(
                            builder.build(),
                            transport -> {
                                transport.setConnectTimeout(uint(timeoutArg(timeoutMs)));
                                transport.setAcknowledgeTimeout(uint(timeoutArg(timeoutMs)));
                            });
            CapturingCertificateValidator validator = pki == null ? null : pki.certificateValidator();
            return new ClientHandle(client, pki == null ? null : pki.trustListCloseable(), validator);
        } catch (IllegalStateException e) {
            closeQuietly(pki);
            throw e;
        } catch (Exception e) {
            closeQuietly(pki);
            throw new OpcUaProbeException(
                    "OPC UA client create failed for " + configuredUrl + ": " + e.getMessage(), e);
        }
    }

    private static EndpointDescription discoverAndRewrite(
            String configuredUrl, long timeoutMs, OpcUaProperties.SecurityConfig security) {
        List<EndpointDescription> endpoints;
        try {
            endpoints =
                    DiscoveryClient.getEndpoints(
                                    configuredUrl,
                                    builder -> {
                                        builder.setConnectTimeout(uint((int) timeoutMs));
                                        builder.setAcknowledgeTimeout(uint((int) timeoutMs));
                                    })
                            .get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new OpcUaUnavailableException(
                    "OPC UA discovery timed out after " + timeoutMs + "ms for " + configuredUrl, e);
        } catch (ExecutionException e) {
            throw new OpcUaUnavailableException(
                    "OPC UA discovery failed for " + configuredUrl + ": " + rootMessage(e), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new OpcUaProbeException("OPC UA discovery interrupted for " + configuredUrl, e);
        }

        EndpointDescription selected = selectEndpoint(endpoints, configuredUrl, security);
        EndpointDescription rewritten = EndpointRewriter.rewrite(selected, configuredUrl);
        log.info(
                "OPC UA endpoints configured={} advertised={} rewritten={} policy={} mode={} identity={}",
                configuredUrl,
                selected.getEndpointUrl(),
                rewritten.getEndpointUrl(),
                security.getPolicy(),
                security.getMode(),
                security.getIdentity());
        return rewritten;
    }

    private static boolean allowsIdentity(EndpointDescription endpoint, OpcUaProperties.SecurityConfig security) {
        UserTokenPolicy[] tokens = requireNonNullElse(endpoint.getUserIdentityTokens(), new UserTokenPolicy[0]);
        if (security.isAnonymous()) {
            return Arrays.stream(tokens).anyMatch(p -> p.getTokenType() == UserTokenType.Anonymous);
        }
        if (security.isUsername()) {
            boolean hasUser =
                    Arrays.stream(tokens).anyMatch(p -> p.getTokenType() == UserTokenType.UserName);
            if (!hasUser) {
                return false;
            }
            if (security.isSignMode()) {
                for (UserTokenPolicy policy : tokens) {
                    if (policy.getTokenType() == UserTokenType.UserName
                            && SecurityPolicy.None.getUri().equals(policy.getSecurityPolicyUri())) {
                        throw new OpcUaSecurityException(
                                OpcUaSecurityFailureCode.POLICY_MISMATCH,
                                "Server advertises plaintext Username token on a Sign-only channel");
                    }
                }
            }
            return true;
        }
        if (security.isX509()) {
            return Arrays.stream(tokens).anyMatch(p -> p.getTokenType() == UserTokenType.Certificate);
        }
        return false;
    }

    private static EndpointDescription selectAnonymousNone(
            List<EndpointDescription> endpoints, String configuredUrl) {
        return endpoints.stream()
                .filter(e -> SecurityPolicy.None.getUri().equals(e.getSecurityPolicyUri()))
                .filter(e -> e.getSecurityMode() == MessageSecurityMode.None)
                .filter(e -> allowsAnonymous(e))
                .findFirst()
                .orElseThrow(
                        () ->
                                new OpcUaProbeException(
                                        "No SecurityPolicy.None + Anonymous endpoint at "
                                                + configuredUrl
                                                + "; discovered policies="
                                                + policies(endpoints)));
    }

    private static boolean allowsAnonymous(EndpointDescription endpoint) {
        return Arrays.stream(
                        requireNonNullElse(endpoint.getUserIdentityTokens(), new UserTokenPolicy[0]))
                .anyMatch(p -> p.getTokenType() == UserTokenType.Anonymous);
    }

    private static SecurityPolicy resolvePolicy(String policyName) {
        if (OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256.equalsIgnoreCase(policyName)) {
            return SecurityPolicy.Basic256Sha256;
        }
        if (OpcUaProperties.SecurityConfig.POLICY_AES128.equalsIgnoreCase(policyName)) {
            return SecurityPolicy.Aes128_Sha256_RsaOaep;
        }
        if (OpcUaProperties.SecurityConfig.POLICY_AES256.equalsIgnoreCase(policyName)) {
            return SecurityPolicy.Aes256_Sha256_RsaPss;
        }
        if (OpcUaProperties.SecurityConfig.POLICY_BASIC256.equalsIgnoreCase(policyName)) {
            return SecurityPolicy.Basic256;
        }
        throw new IllegalStateException("Unsupported security policy " + policyName);
    }

    private static MessageSecurityMode resolveMessageMode(OpcUaProperties.SecurityConfig security) {
        if (security.isSignMode()) {
            return MessageSecurityMode.Sign;
        }
        return MessageSecurityMode.SignAndEncrypt;
    }

    private static String policies(List<EndpointDescription> endpoints) {
        return endpoints.stream()
                .map(
                        e ->
                                e.getSecurityPolicyUri()
                                        + "/"
                                        + e.getSecurityMode())
                .collect(Collectors.joining(", "));
    }

    private static void closeQuietly(OpcUaPkiMaterial.Loaded pki) {
        if (pki == null || pki.trustListCloseable() == null) {
            return;
        }
        try {
            pki.trustListCloseable().close();
        } catch (Exception ignored) {
            // best-effort
        }
    }

    private static int timeoutArg(long timeoutMs) {
        return (int) Math.max(1L, Math.min(timeoutMs, Integer.MAX_VALUE));
    }

    private static String rootMessage(ExecutionException e) {
        Throwable cause = e.getCause() == null ? e : e.getCause();
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }
}