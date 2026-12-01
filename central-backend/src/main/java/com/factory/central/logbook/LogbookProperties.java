package com.factory.central.logbook;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.logbook")
public class LogbookProperties {

    private String publicBaseUrl = "http://localhost:3000";
    private final WebAuthn webauthn = new WebAuthn();
    private final Enrollment enrollment = new Enrollment();
    private final Catalog catalog = new Catalog();
    private final StepUp stepUp = new StepUp();

    public String getPublicBaseUrl() {
        return publicBaseUrl;
    }

    public void setPublicBaseUrl(String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl;
    }

    public WebAuthn getWebauthn() {
        return webauthn;
    }

    public Enrollment getEnrollment() {
        return enrollment;
    }

    public Catalog getCatalog() {
        return catalog;
    }

    public StepUp getStepUp() {
        return stepUp;
    }

    public List<String> allowedOriginsList() {
        String raw = webauthn.getAllowedOrigins();
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return List.copyOf(out);
    }

    public static class WebAuthn {
        private String rpId = "localhost";
        private String rpName = "Smart Factory Round";
        private String allowedOrigins = "http://localhost:3000";
        private long challengeTtlSeconds = 120;
        private int maxPendingChallenges = 1024;

        public String getRpId() {
            return rpId;
        }

        public void setRpId(String rpId) {
            this.rpId = rpId;
        }

        public String getRpName() {
            return rpName;
        }

        public void setRpName(String rpName) {
            this.rpName = rpName;
        }

        public String getAllowedOrigins() {
            return allowedOrigins;
        }

        public void setAllowedOrigins(String allowedOrigins) {
            this.allowedOrigins = allowedOrigins;
        }

        public long getChallengeTtlSeconds() {
            if (challengeTtlSeconds < 60) {
                return 60;
            }
            if (challengeTtlSeconds > 120) {
                return 120;
            }
            return challengeTtlSeconds;
        }

        public void setChallengeTtlSeconds(long challengeTtlSeconds) {
            this.challengeTtlSeconds = challengeTtlSeconds;
        }

        public int getMaxPendingChallenges() {
            return maxPendingChallenges < 1 ? 1024 : maxPendingChallenges;
        }

        public void setMaxPendingChallenges(int maxPendingChallenges) {
            this.maxPendingChallenges = maxPendingChallenges;
        }
    }

    public static class StepUp {
        private String cookieName = "SF_ROUND_STEPUP";
        private long ttlSeconds = 900;
        private String secret = "";

        public String getCookieName() {
            return cookieName == null || cookieName.isBlank() ? "SF_ROUND_STEPUP" : cookieName.trim();
        }

        public void setCookieName(String cookieName) {
            this.cookieName = cookieName;
        }

        public long getTtlSeconds() {
            return ttlSeconds < 60 ? 900 : ttlSeconds;
        }

        public void setTtlSeconds(long ttlSeconds) {
            this.ttlSeconds = ttlSeconds;
        }

        public String getSecret() {
            return secret == null ? "" : secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }
    }

    public static class Enrollment {
        private long tokenTtlSeconds = 900;

        public long getTokenTtlSeconds() {
            return tokenTtlSeconds;
        }

        public void setTokenTtlSeconds(long tokenTtlSeconds) {
            this.tokenTtlSeconds = tokenTtlSeconds;
        }
    }

    public static class Catalog {
        private long maxUploadBytes = 2_097_152;
        private int maxRows = 2000;
        private double zipMinInflateRatio = 0.01d;
        private long zipMaxEntryBytes = 5_242_880;
        private long zipMaxTextSize = 10_485_760;

        public long getMaxUploadBytes() {
            return maxUploadBytes;
        }

        public void setMaxUploadBytes(long maxUploadBytes) {
            this.maxUploadBytes = maxUploadBytes;
        }

        public int getMaxRows() {
            return maxRows;
        }

        public void setMaxRows(int maxRows) {
            this.maxRows = maxRows;
        }

        public double getZipMinInflateRatio() {
            return zipMinInflateRatio;
        }

        public void setZipMinInflateRatio(double zipMinInflateRatio) {
            this.zipMinInflateRatio = zipMinInflateRatio;
        }

        public long getZipMaxEntryBytes() {
            return zipMaxEntryBytes;
        }

        public void setZipMaxEntryBytes(long zipMaxEntryBytes) {
            this.zipMaxEntryBytes = zipMaxEntryBytes;
        }

        public long getZipMaxTextSize() {
            return zipMaxTextSize;
        }

        public void setZipMaxTextSize(long zipMaxTextSize) {
            this.zipMaxTextSize = zipMaxTextSize;
        }
    }
}