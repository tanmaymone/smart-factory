package com.factory.central.access;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.auth")
public class AuthProperties {

    private String sessionCookieName = "SF_SESSION";
    private long sessionTtlSeconds = 28_800L;
    private String publicBaseUrl = "http://localhost:3000";
    private final BootstrapAdmin bootstrapAdmin = new BootstrapAdmin();
    private String bootstrapEdgeTokens = "";
    private final Webauthn webauthn = new Webauthn();
    private final Face face = new Face();
    private final Enrollment enrollment = new Enrollment();

    public String getSessionCookieName() {
        return sessionCookieName == null || sessionCookieName.isBlank() ? "SF_SESSION" : sessionCookieName.trim();
    }

    public void setSessionCookieName(String sessionCookieName) {
        this.sessionCookieName = sessionCookieName;
    }

    public long getSessionTtlSeconds() {
        return sessionTtlSeconds < 60 ? 28_800L : sessionTtlSeconds;
    }

    public void setSessionTtlSeconds(long sessionTtlSeconds) {
        this.sessionTtlSeconds = sessionTtlSeconds;
    }

    public BootstrapAdmin getBootstrapAdmin() {
        return bootstrapAdmin;
    }

    public String getBootstrapEdgeTokens() {
        return bootstrapEdgeTokens == null ? "" : bootstrapEdgeTokens;
    }

    public void setBootstrapEdgeTokens(String bootstrapEdgeTokens) {
        this.bootstrapEdgeTokens = bootstrapEdgeTokens;
    }

    public String getPublicBaseUrl() {
        return publicBaseUrl == null || publicBaseUrl.isBlank() ? "http://localhost:3000" : publicBaseUrl.trim();
    }

    public void setPublicBaseUrl(String publicBaseUrl) {
        this.publicBaseUrl = publicBaseUrl;
    }

    public Webauthn getWebauthn() {
        return webauthn;
    }

    public Face getFace() {
        return face;
    }

    public Enrollment getEnrollment() {
        return enrollment;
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

    public static class Webauthn {
        private String rpId = "localhost";
        private String rpName = "Smart Factory";
        private String allowedOrigins = "http://localhost:3000";
        private long challengeTtlSeconds = 120;
        private int maxPendingChallenges = 1024;

        public String getRpId() {
            return rpId == null || rpId.isBlank() ? "localhost" : rpId.trim();
        }

        public void setRpId(String rpId) {
            this.rpId = rpId;
        }

        public String getRpName() {
            return rpName == null || rpName.isBlank() ? "Smart Factory" : rpName.trim();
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
            return maxPendingChallenges < 64 ? 64 : maxPendingChallenges;
        }

        public void setMaxPendingChallenges(int maxPendingChallenges) {
            this.maxPendingChallenges = maxPendingChallenges;
        }
    }

    public static class Face {
        private String verifyUrl = "";
        private String apiKey = "";
        private double matchThreshold = 0.8;
        private long timeoutMs = 8_000;

        public String getVerifyUrl() {
            return verifyUrl == null ? "" : verifyUrl.trim();
        }

        public void setVerifyUrl(String verifyUrl) {
            this.verifyUrl = verifyUrl;
        }

        public String getApiKey() {
            return apiKey == null ? "" : apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public double getMatchThreshold() {
            return matchThreshold <= 0 || matchThreshold > 1 ? 0.8 : matchThreshold;
        }

        public void setMatchThreshold(double matchThreshold) {
            this.matchThreshold = matchThreshold;
        }

        public long getTimeoutMs() {
            if (timeoutMs < 1000) {
                return 1000;
            }
            if (timeoutMs > 20_000) {
                return 20_000;
            }
            return timeoutMs;
        }

        public void setTimeoutMs(long timeoutMs) {
            this.timeoutMs = timeoutMs;
        }
    }

    public static class Enrollment {
        private long tokenTtlSeconds = 900;

        public long getTokenTtlSeconds() {
            if (tokenTtlSeconds < 60) {
                return 60;
            }
            if (tokenTtlSeconds > 900) {
                return 900;
            }
            return tokenTtlSeconds;
        }

        public void setTokenTtlSeconds(long tokenTtlSeconds) {
            this.tokenTtlSeconds = tokenTtlSeconds;
        }
    }

    public static class BootstrapAdmin {
        private String actorId = "";
        private String password = "";
        private String displayName = "Bootstrap Admin";

        public String getActorId() {
            return actorId == null ? "" : actorId.trim();
        }

        public void setActorId(String actorId) {
            this.actorId = actorId;
        }

        public String getPassword() {
            return password == null ? "" : password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getDisplayName() {
            return displayName == null || displayName.isBlank() ? "Bootstrap Admin" : displayName.trim();
        }

        public void setDisplayName(String displayName) {
            this.displayName = displayName;
        }
    }
}