package com.factory.edge.opcua;

import com.factory.edge.web.EdgeStatusSnapshot.CertificateSummary;
import com.factory.edge.web.EdgeStatusSnapshot.OpcUaSecurityStatus;
import com.factory.edge.web.EdgeStatusSnapshot.RejectedCertSummary;
import com.factory.edge.web.TrustStoreSnapshot;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Filesystem-backed OPC UA trust store inspection and quarantine promotion (edge-local PKI dir). */
@Service
public class OpcUaTrustStoreService {

    private final OpcUaProperties properties;
    private final Object lock = new Object();

    public OpcUaTrustStoreService(OpcUaProperties properties) {
        this.properties = properties;
    }

    public boolean pkiConfigured() {
        String pkiDir = properties.getSecurity().getPkiDir();
        if (pkiDir == null || pkiDir.isBlank()) {
            return false;
        }
        Path root = Path.of(pkiDir).toAbsolutePath().normalize();
        return Files.isDirectory(root) && Files.isReadable(root);
    }

    public TrustStoreSnapshot snapshot() {
        OpcUaProperties.SecurityConfig security = properties.getSecurity();
        if (!pkiConfigured()) {
            return new TrustStoreSnapshot(
                    false,
                    security.getPolicy(),
                    security.getMode(),
                    security.getIdentity(),
                    null,
                    null,
                    List.of(),
                    List.of(),
                    List.of());
        }
        Path root = pkiDirRoot();
        CertificateSummary client = summarizeFile(resolveOwnCert(root));
        CertificateSummary user = summarizeOptional(security.getUserCertPath());
        return new TrustStoreSnapshot(
                true,
                security.getPolicy(),
                security.getMode(),
                security.getIdentity(),
                client,
                user,
                listTrusted(root.resolve("trusted").resolve("certs")),
                listTrusted(root.resolve("issuer").resolve("certs")),
                listRejected(root.resolve("rejected")));
    }

    public OpcUaSecurityStatus securityStatus() {
        if (!pkiConfigured()) {
            return new OpcUaSecurityStatus(
                    properties.getSecurity().getPolicy(),
                    properties.getSecurity().getMode(),
                    properties.getSecurity().getIdentity(),
                    false,
                    null,
                    null,
                    0,
                    0,
                    0,
                    List.of());
        }
        Path root = pkiDirRoot();
        CertificateSummary client = summarizeFile(resolveOwnCert(root));
        CertificateSummary user = summarizeOptional(properties.getSecurity().getUserCertPath());
        List<CertificateSummary> trusted = listTrusted(root.resolve("trusted").resolve("certs"));
        List<CertificateSummary> issuers = listTrusted(root.resolve("issuer").resolve("certs"));
        List<RejectedCertSummary> rejected = listRejected(root.resolve("rejected"));
        return new OpcUaSecurityStatus(
                properties.getSecurity().getPolicy(),
                properties.getSecurity().getMode(),
                properties.getSecurity().getIdentity(),
                true,
                client,
                user,
                trusted.size(),
                issuers.size(),
                rejected.size(),
                rejected);
    }

    public String trustedDirectoryDigest() {
        if (!pkiConfigured()) {
            return "";
        }
        Path trusted = pkiDirRoot().resolve("trusted").resolve("certs");
        if (!Files.isDirectory(trusted)) {
            return "";
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (Stream<Path> paths = Files.list(trusted)) {
                paths.filter(Files::isRegularFile)
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .forEach(
                                path -> {
                                    try {
                                        String line =
                                                path.getFileName()
                                                        + ":"
                                                        + Files.size(path)
                                                        + ":"
                                                        + Files.getLastModifiedTime(path).toMillis();
                                        digest.update(line.getBytes(StandardCharsets.UTF_8));
                                    } catch (IOException ignored) {
                                        // skip unreadable entry
                                    }
                                });
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception e) {
            return "";
        }
    }

  /**
     * Atomically promotes a quarantined certificate into {@code trusted/certs/} and removes it from
     * {@code rejected/}.
     */
    public X509Certificate promoteRejectedCertificate(String thumbprint) throws Exception {
        Path rejectedDir = pkiDirRoot().resolve("rejected");
        Path trustedCerts = pkiDirRoot().resolve("trusted").resolve("certs");
        Files.createDirectories(trustedCerts);
        synchronized (lock) {
            Path source = locateRejected(rejectedDir, thumbprint);
            if (source == null) {
                throw new IllegalStateException("REJECTED_CERT_NOT_FOUND");
            }
            X509Certificate certificate = readCertificate(source);
            String sha256 = CertificateMetadata.thumbprintSha256(certificate).toLowerCase(Locale.ROOT);
            Path target = trustedCerts.resolve(sha256 + ".der");
            Path tmp = trustedCerts.resolve(sha256 + ".der.tmp");
            byte[] encoded = certificate.getEncoded();
            Files.write(tmp, encoded);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            Files.deleteIfExists(source);
            return certificate;
        }
    }

    public void deleteRejectedCertificate(String thumbprint) throws IOException {
        Path rejectedDir = pkiDirRoot().resolve("rejected");
        synchronized (lock) {
            Path source = locateRejected(rejectedDir, thumbprint);
            if (source == null) {
                throw new IllegalStateException("REJECTED_CERT_NOT_FOUND");
            }
            Files.deleteIfExists(source);
        }
    }

    private Path pkiDirRoot() {
        return Path.of(properties.getSecurity().getPkiDir()).toAbsolutePath().normalize();
    }

    private static Path resolveOwnCert(Path root) {
        Path der = root.resolve("own").resolve("cert.der");
        if (Files.isRegularFile(der)) {
            return der;
        }
        return root.resolve("own").resolve("cert.pem");
    }

    private static Path locateRejected(Path rejectedDir, String thumbprint) throws IOException {
        if (!Files.isDirectory(rejectedDir)) {
            return null;
        }
        String normalized = thumbprint.trim().toLowerCase(Locale.ROOT);
        try (Stream<Path> paths = Files.list(rejectedDir)) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                try {
                    X509Certificate certificate = readCertificate(path);
                    if (CertificateMetadata.thumbprintMatches(certificate, normalized)) {
                        return path;
                    }
                } catch (Exception ignored) {
                    // continue
                }
            }
        }
        return null;
    }

    private static List<CertificateSummary> listTrusted(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        List<CertificateSummary> rows = new ArrayList<>();
        try (Stream<Path> paths = Files.list(directory)) {
            paths.filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .forEach(
                            path -> {
                                CertificateSummary row = summarizeFile(path);
                                if (row != null) {
                                    rows.add(row);
                                }
                            });
        } catch (IOException ignored) {
            return List.of();
        }
        return List.copyOf(rows);
    }

    private static List<RejectedCertSummary> listRejected(Path directory) {
        if (!Files.isDirectory(directory)) {
            return List.of();
        }
        List<RejectedCertSummary> rows = new ArrayList<>();
        try (Stream<Path> paths = Files.list(directory)) {
            for (Path path : paths.filter(Files::isRegularFile).sorted().toList()) {
                try {
                    X509Certificate certificate = readCertificate(path);
                    Instant rejectedAt =
                            Files.getLastModifiedTime(path).toInstant();
                    CertificateMetadata.Summary summary = CertificateMetadata.summarize(certificate);
                    rows.add(
                            new RejectedCertSummary(
                                    summary.thumbprintSha256(),
                                    summary.thumbprintSha1(),
                                    path.getFileName().toString(),
                                    summary.subject(),
                                    summary.issuer(),
                                    summary.notBefore(),
                                    summary.notAfter(),
                                    rejectedAt));
                } catch (Exception ignored) {
                    // skip corrupt file
                }
            }
        } catch (IOException ignored) {
            return List.of();
        }
        return List.copyOf(rows);
    }

    private static CertificateSummary summarizeOptional(String pathText) {
        if (pathText == null || pathText.isBlank()) {
            return null;
        }
        Path path = Path.of(pathText).toAbsolutePath().normalize();
        if (!Files.isRegularFile(path)) {
            return null;
        }
        return summarizeFile(path);
    }

    private static CertificateSummary summarizeFile(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return null;
        }
        try {
            CertificateMetadata.Summary summary = CertificateMetadata.summarize(readCertificate(path));
            return new CertificateSummary(
                    summary.thumbprintSha256(),
                    summary.thumbprintSha1(),
                    summary.subject(),
                    summary.issuer(),
                    summary.applicationUri(),
                    summary.notBefore(),
                    summary.notAfter(),
                    summary.expired());
        } catch (Exception e) {
            return null;
        }
    }

    private static X509Certificate readCertificate(Path path) throws Exception {
        try (InputStream in = Files.newInputStream(path)) {
            return (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(in);
        }
    }
}