package com.factory.edge.opcua;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.function.Supplier;
import org.eclipse.milo.opcua.sdk.client.identity.AnonymousProvider;
import org.eclipse.milo.opcua.sdk.client.identity.IdentityProvider;
import org.eclipse.milo.opcua.sdk.client.identity.UsernameProvider;
import org.eclipse.milo.opcua.sdk.client.identity.X509IdentityProvider;
import org.eclipse.milo.opcua.stack.core.security.CertificateValidator;
import org.eclipse.milo.opcua.stack.core.security.DefaultClientCertificateValidator;
import org.eclipse.milo.opcua.stack.core.security.FileBasedCertificateQuarantine;
import org.eclipse.milo.opcua.stack.core.security.FileBasedTrustListManager;
import org.eclipse.milo.opcua.stack.core.security.SecurityPolicy;
import org.eclipse.milo.opcua.stack.core.types.structured.UserTokenPolicy;
import org.eclipse.milo.opcua.stack.core.util.CertificateUtil;

/**
 * Loads client key material and trust list from {@code app.opcua.security.pki-dir}. Layout:
 *
 * <pre>
 * pki-dir/
 *   own/cert.der (or own/cert.pem)
 *   own/private-key.pem
 *   trusted/certs/
 *   trusted/crl/
 *   issuer/certs/
 *   issuer/crl/
 *   rejected/
 * </pre>
 */
final class OpcUaPkiMaterial {

    record Loaded(
            KeyPair keyPair,
            X509Certificate certificate,
            CapturingCertificateValidator certificateValidator,
            AutoCloseable trustListCloseable,
            String applicationUri) {

        CertificateValidator validator() {
            return certificateValidator;
        }
    }

    private OpcUaPkiMaterial() {}

    static void validateConfiguredMaterial(OpcUaProperties.SecurityConfig security) {
        if (!security.requiresPki()) {
            return;
        }
        Loaded loaded = load(security, false);
        try {
            if (security.isUsername()) {
                resolvePassword(security);
            }
            if (security.isX509()) {
                loadUserCertificateAndKey(security.getUserCertPath(), security.getUserKeyPath());
            }
        } finally {
            if (loaded.trustListCloseable() != null) {
                try {
                    loaded.trustListCloseable().close();
                } catch (Exception ignored) {
                    // best-effort cleanup of file watch handle
                }
            }
        }
    }

    static Loaded load(String pkiDir) {
        OpcUaProperties.SecurityConfig security = new OpcUaProperties.SecurityConfig();
        security.setPolicy(OpcUaProperties.SecurityConfig.POLICY_BASIC256SHA256);
        security.setMode(OpcUaProperties.SecurityConfig.MODE_SIGN_AND_ENCRYPT);
        security.setIdentity(OpcUaProperties.SecurityConfig.IDENTITY_ANONYMOUS);
        security.setPkiDir(pkiDir);
        security.setMaxRejectedCerts(64);
        return load(security, true);
    }

    static Loaded load(OpcUaProperties.SecurityConfig security, boolean allowEmptyTrusted) {
        Path root = requireReadableDir(security.getPkiDir(), "app.opcua.security.pki-dir");
        Path ownCert = resolveOwnCert(root);
        Path ownKey = root.resolve("own").resolve("private-key.pem");
        requireReadableFile(ownKey, "own/private-key.pem");

        try {
            X509Certificate certificate = readCertificate(ownCert);
            PrivateKey privateKey = readPrivateKey(ownKey);
            verifyKeyPair(certificate.getPublicKey(), privateKey);
            KeyPair keyPair = new KeyPair(certificate.getPublicKey(), privateKey);

            Path trustedCerts = root.resolve("trusted").resolve("certs");
            ensureDirectory(trustedCerts, "trusted/certs");
            Files.createDirectories(root.resolve("issuer").resolve("certs"));
            Files.createDirectories(root.resolve("issuer").resolve("crl"));
            Files.createDirectories(root.resolve("trusted").resolve("crl"));

            Path rejectedDir = root.resolve("rejected");
            Files.createDirectories(rejectedDir);
            FileBasedCertificateQuarantine quarantine =
                    new FileBasedCertificateQuarantine(rejectedDir.toFile(), security.getMaxRejectedCerts());

            FileBasedTrustListManager trustList = FileBasedTrustListManager.createAndInitialize(root);
            CertificateValidator base = new DefaultClientCertificateValidator(trustList, quarantine);
            CapturingCertificateValidator validator = new CapturingCertificateValidator(base);

            String applicationUri = resolveApplicationUri(security, certificate);
            return new Loaded(keyPair, certificate, validator, trustList, applicationUri);
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to load OPC UA PKI from " + root + ": " + e.getMessage(), e);
        }
    }

    static IdentityProvider loadUserIdentity(OpcUaProperties.SecurityConfig security) {
        if (security.isAnonymous()) {
            return AnonymousProvider.INSTANCE;
        }
        if (security.isUsername()) {
            String password = resolvePassword(security);
            return new UsernameProvider(
                    security.getUsername(),
                    password,
                    null,
                    policies -> selectUsernamePolicy(security, policies));
        }
        if (security.isX509()) {
            Loaded user = loadUserCertificateAndKey(security.getUserCertPath(), security.getUserKeyPath());
            return new X509IdentityProvider(user.certificate(), user.keyPair().getPrivate());
        }
        throw new IllegalStateException("Unsupported app.opcua.security.identity=" + security.getIdentity());
    }

    private static UserTokenPolicy selectUsernamePolicy(
            OpcUaProperties.SecurityConfig security, List<UserTokenPolicy> policies) {
        if (policies == null || policies.isEmpty()) {
            return null;
        }
        if (security.isSignMode()) {
            for (UserTokenPolicy policy : policies) {
                String uri = policy.getSecurityPolicyUri();
                if (uri != null && SecurityPolicy.None.getUri().equals(uri)) {
                    throw new OpcUaSecurityException(
                            OpcUaSecurityFailureCode.POLICY_MISMATCH,
                            "Username token would be sent in plaintext on a Sign-only channel");
                }
            }
        }
        return policies.get(0);
    }

    private static String resolveApplicationUri(OpcUaProperties.SecurityConfig security, X509Certificate certificate) {
        if (security.getApplicationUri() != null && !security.getApplicationUri().isBlank()) {
            return security.getApplicationUri().trim();
        }
        return CertificateUtil.getSanUri(certificate)
                .orElse("urn:smart-factory:plant-edge");
    }

    private static Path resolveOwnCert(Path root) {
        Path der = root.resolve("own").resolve("cert.der");
        if (Files.isRegularFile(der) && Files.isReadable(der)) {
            return der;
        }
        Path pem = root.resolve("own").resolve("cert.pem");
        requireReadableFile(pem, "own/cert.pem or own/cert.der");
        return pem;
    }

    private static Loaded loadUserCertificateAndKey(String certPath, String keyPath) {
        Path cert = Path.of(certPath).toAbsolutePath().normalize();
        Path key = Path.of(keyPath).toAbsolutePath().normalize();
        try {
            X509Certificate certificate = readCertificate(cert);
            PrivateKey privateKey = readPrivateKey(key);
            verifyKeyPair(certificate.getPublicKey(), privateKey);
            KeyPair keyPair = new KeyPair(certificate.getPublicKey(), privateKey);
            return new Loaded(keyPair, certificate, null, null, null);
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to load OPC UA user identity from " + cert + " and " + key + ": " + e.getMessage(), e);
        }
    }

    private static String resolvePassword(OpcUaProperties.SecurityConfig security) {
        if (security.getPassword() != null && !security.getPassword().isBlank()) {
            return security.getPassword();
        }
        try {
            String text = Files.readString(Path.of(security.getPasswordFile()), StandardCharsets.UTF_8).trim();
            if (text.isBlank()) {
                throw new IllegalStateException("app.opcua.security.password-file is empty");
            }
            return text;
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Cannot read app.opcua.security.password-file: " + security.getPasswordFile(), e);
        }
    }

    private static void verifyKeyPair(PublicKey publicKey, PrivateKey privateKey) throws Exception {
        byte[] challenge = "smart-factory-opcua-keycheck".getBytes(StandardCharsets.UTF_8);
        var signer = java.security.Signature.getInstance("SHA256withRSA");
        signer.initSign(privateKey);
        signer.update(challenge);
        byte[] signature = signer.sign();
        var verifier = java.security.Signature.getInstance("SHA256withRSA");
        verifier.initVerify(publicKey);
        verifier.update(challenge);
        if (!verifier.verify(signature)) {
            throw new IllegalStateException("Certificate public key does not match private-key.pem");
        }
    }

    private static Path requireReadableDir(String pathText, String label) {
        if (pathText == null || pathText.isBlank()) {
            throw new IllegalStateException(label + " is required for secured OPC UA");
        }
        Path path = Path.of(pathText).toAbsolutePath().normalize();
        if (!Files.isDirectory(path) || !Files.isReadable(path)) {
            throw new IllegalStateException(label + " must be a readable directory: " + path);
        }
        return path;
    }

    private static void ensureDirectory(Path path, String label) throws IOException {
        if (!Files.exists(path)) {
            Files.createDirectories(path);
        }
        if (!Files.isDirectory(path) || !Files.isReadable(path)) {
            throw new IllegalStateException(
                    "app.opcua.security.pki-dir " + label + " must be a readable directory: " + path);
        }
    }

    private static void requireReadableFile(Path path, String label) {
        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            throw new IllegalStateException(
                    "app.opcua.security.pki-dir " + label + " must be a readable file: " + path);
        }
    }

    private static X509Certificate readCertificate(Path path) throws Exception {
        try (InputStream in = Files.newInputStream(path)) {
            return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
        }
    }

    private static PrivateKey readPrivateKey(Path path) throws Exception {
        String pem = Files.readString(path, StandardCharsets.US_ASCII);
        String normalized =
                pem.replace("-----BEGIN PRIVATE KEY-----", "")
                        .replace("-----END PRIVATE KEY-----", "")
                        .replaceAll("\\s", "");
        if (normalized.isBlank()) {
            throw new IllegalStateException("private-key.pem is empty: " + path);
        }
        byte[] der = Base64.getDecoder().decode(normalized);
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
    }
}