package com.factory.edge.web;

import com.factory.edge.web.EdgeStatusSnapshot.CertificateSummary;
import com.factory.edge.web.EdgeStatusSnapshot.RejectedCertSummary;
import java.util.List;

public record TrustStoreSnapshot(
        boolean pkiConfigured,
        String policy,
        String mode,
        String identity,
        CertificateSummary clientCertificate,
        CertificateSummary userCertificate,
        List<CertificateSummary> trustedCertificates,
        List<CertificateSummary> issuerCertificates,
        List<RejectedCertSummary> rejectedCertificates) {}