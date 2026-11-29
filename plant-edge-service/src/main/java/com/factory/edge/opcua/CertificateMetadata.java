package com.factory.edge.opcua;

import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import org.eclipse.milo.opcua.stack.core.util.CertificateUtil;

public final class CertificateMetadata {

    private CertificateMetadata() {}

    public record Summary(
            String thumbprintSha256,
            String thumbprintSha1,
            String subject,
            String issuer,
            String applicationUri,
            Instant notBefore,
            Instant notAfter,
            boolean expired) {}

    public static Summary summarize(X509Certificate certificate) {
        if (certificate == null) {
            return null;
        }
        Instant now = Instant.now();
        Instant notAfter = certificate.getNotAfter().toInstant();
        return new Summary(
                thumbprintSha256(certificate),
                thumbprintSha1(certificate),
                certificate.getSubjectX500Principal().getName(),
                certificate.getIssuerX500Principal().getName(),
                CertificateUtil.getSanUri(certificate).orElse(null),
                certificate.getNotBefore().toInstant(),
                notAfter,
                now.isAfter(notAfter));
    }

    public static List<Summary> summarizeAll(Collection<X509Certificate> certificates) {
        List<Summary> rows = new ArrayList<>();
        if (certificates == null) {
            return rows;
        }
        for (X509Certificate certificate : certificates) {
            Summary row = summarize(certificate);
            if (row != null) {
                rows.add(row);
            }
        }
        return List.copyOf(rows);
    }

    public static String thumbprintSha256(X509Certificate certificate) {
        return hexDigest(certificate, "SHA-256");
    }

    public static String thumbprintSha1(X509Certificate certificate) {
        return hexDigest(certificate, "SHA-1");
    }

    public static boolean thumbprintMatches(X509Certificate certificate, String thumbprint) {
        if (certificate == null || thumbprint == null || thumbprint.isBlank()) {
            return false;
        }
        String normalized = thumbprint.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() == 64) {
            return thumbprintSha256(certificate).equals(normalized);
        }
        if (normalized.length() == 40) {
            return thumbprintSha1(certificate).equals(normalized);
        }
        return false;
    }

    private static String hexDigest(X509Certificate certificate, String algorithm) {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            return HexFormat.of().formatHex(digest.digest(certificate.getEncoded())).toLowerCase(Locale.ROOT);
        } catch (Exception e) {
            throw new IllegalStateException("Cannot compute certificate " + algorithm + " thumbprint", e);
        }
    }
}