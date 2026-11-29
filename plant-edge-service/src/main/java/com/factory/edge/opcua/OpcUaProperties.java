package com.factory.edge.opcua;

import jakarta.annotation.PostConstruct;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.opcua")
public class OpcUaProperties {

    private String endpointUrl = "opc.tcp://localhost:53530/OPCUA/SimulationServer";
    private long requestTimeoutMs = 5000;
    private double publishingIntervalMs = 500;
    private int monitoredItemQueueSize = 10;
    private long reconnectInitialMs = 1000;
    private long reconnectMaxMs = 30000;
    private SecurityConfig security = new SecurityConfig();
    private List<TagConfig> tags = new ArrayList<>();

    @PostConstruct
    void validate() {
        if (reconnectInitialMs < 1) {
            throw new IllegalStateException("app.opcua.reconnect-initial-ms must be >= 1");
        }
        if (reconnectMaxMs < reconnectInitialMs) {
            throw new IllegalStateException(
                    "app.opcua.reconnect-max-ms must be >= reconnect-initial-ms");
        }
        security.validate();
        for (TagConfig tag : tags) {
            if (tag.getDeadband() < 0.0) {
                throw new IllegalStateException(
                        "app.opcua.tags deadband must be >= 0 for tagCode="
                                + tag.getTagCode()
                                + " siteId="
                                + tag.getSiteId()
                                + " lineId="
                                + tag.getLineId()
                                + " but was "
                                + tag.getDeadband());
            }
        }
    }

    public String getEndpointUrl() {
        return endpointUrl;
    }

    public void setEndpointUrl(String endpointUrl) {
        this.endpointUrl = endpointUrl;
    }

    public long getRequestTimeoutMs() {
        return requestTimeoutMs;
    }

    public void setRequestTimeoutMs(long requestTimeoutMs) {
        this.requestTimeoutMs = requestTimeoutMs;
    }

    public double getPublishingIntervalMs() {
        return publishingIntervalMs;
    }

    public void setPublishingIntervalMs(double publishingIntervalMs) {
        this.publishingIntervalMs = publishingIntervalMs;
    }

    public int getMonitoredItemQueueSize() {
        return monitoredItemQueueSize;
    }

    public void setMonitoredItemQueueSize(int monitoredItemQueueSize) {
        this.monitoredItemQueueSize = monitoredItemQueueSize;
    }

    public long getReconnectInitialMs() {
        return reconnectInitialMs;
    }

    public void setReconnectInitialMs(long reconnectInitialMs) {
        this.reconnectInitialMs = reconnectInitialMs;
    }

    public long getReconnectMaxMs() {
        return reconnectMaxMs;
    }

    public void setReconnectMaxMs(long reconnectMaxMs) {
        this.reconnectMaxMs = reconnectMaxMs;
    }

    public SecurityConfig getSecurity() {
        return security;
    }

    public void setSecurity(SecurityConfig security) {
        this.security = security == null ? new SecurityConfig() : security;
    }

    public List<TagConfig> getTags() {
        return tags;
    }

    public void setTags(List<TagConfig> tags) {
        this.tags = tags == null ? new ArrayList<>() : tags;
    }

    public static class SecurityConfig {
        public static final String POLICY_NONE = "None";
        public static final String POLICY_BASIC256 = "Basic256";
        public static final String POLICY_BASIC256SHA256 = "Basic256Sha256";
        public static final String POLICY_AES128 = "Aes128_Sha256_RsaOaep";
        public static final String POLICY_AES256 = "Aes256_Sha256_RsaPss";

        public static final String MODE_NONE = "None";
        public static final String MODE_SIGN = "Sign";
        public static final String MODE_SIGN_AND_ENCRYPT = "SignAndEncrypt";

        public static final String IDENTITY_ANONYMOUS = "anonymous";
        public static final String IDENTITY_USERNAME = "username";
        public static final String IDENTITY_X509 = "x509";

        private String policy = POLICY_NONE;
        private String mode = "";
        private String identity = IDENTITY_ANONYMOUS;
        private String pkiDir = "";
        private String applicationUri = "";
        private String username = "";
        private String password = "";
        private String passwordFile = "";
        private String userCertPath = "";
        private String userKeyPath = "";
        private int maxRejectedCerts = 64;

        void validate() {
            normalizeAndValidatePolicy();
            normalizeAndValidateMode();
            normalizeAndValidateIdentity();
            if (maxRejectedCerts < 1 || maxRejectedCerts > 256) {
                throw new IllegalStateException("app.opcua.security.max-rejected-certs must be between 1 and 256");
            }
            if (!isNonePolicy()) {
                requireNonBlankPkiDir();
                OpcUaPkiMaterial.validateConfiguredMaterial(this);
            }
        }

        private void normalizeAndValidatePolicy() {
            String p = policy == null ? "" : policy.trim();
            if (p.isEmpty()) {
                policy = POLICY_NONE;
                return;
            }
            if (POLICY_NONE.equalsIgnoreCase(p)) {
                policy = POLICY_NONE;
                return;
            }
            if ("Basic128Rsa15".equalsIgnoreCase(p)) {
                throw new IllegalStateException("app.opcua.security.policy Basic128Rsa15 is not supported");
            }
            if (POLICY_BASIC256.equalsIgnoreCase(p)) {
                policy = POLICY_BASIC256;
                return;
            }
            if (POLICY_BASIC256SHA256.equalsIgnoreCase(p)) {
                policy = POLICY_BASIC256SHA256;
                return;
            }
            if (POLICY_AES128.equalsIgnoreCase(p)) {
                policy = POLICY_AES128;
                return;
            }
            if (POLICY_AES256.equalsIgnoreCase(p)) {
                policy = POLICY_AES256;
                return;
            }
            throw new IllegalStateException(
                    "app.opcua.security.policy must be None, Basic256Sha256, Aes128_Sha256_RsaOaep,"
                            + " Aes256_Sha256_RsaPss, or Basic256 but was "
                            + policy);
        }

        private void normalizeAndValidateMode() {
            String m = mode == null ? "" : mode.trim();
            if (m.isEmpty()) {
                mode = isNonePolicy() ? MODE_NONE : MODE_SIGN_AND_ENCRYPT;
            } else if (MODE_NONE.equalsIgnoreCase(m)) {
                mode = MODE_NONE;
            } else if (MODE_SIGN.equalsIgnoreCase(m)) {
                mode = MODE_SIGN;
            } else if (MODE_SIGN_AND_ENCRYPT.equalsIgnoreCase(m)) {
                mode = MODE_SIGN_AND_ENCRYPT;
            } else {
                throw new IllegalStateException(
                        "app.opcua.security.mode must be None, Sign, or SignAndEncrypt but was " + mode);
            }
            if (isNonePolicy() && !MODE_NONE.equals(mode)) {
                throw new IllegalStateException("app.opcua.security.mode must be None when policy is None");
            }
            if (!isNonePolicy() && MODE_NONE.equals(mode)) {
                throw new IllegalStateException(
                        "app.opcua.security.mode must be Sign or SignAndEncrypt when policy is not None");
            }
        }

        private void normalizeAndValidateIdentity() {
            String id = identity == null ? "" : identity.trim().toLowerCase(Locale.ROOT);
            if (id.isEmpty()) {
                identity = IDENTITY_ANONYMOUS;
            } else if (IDENTITY_ANONYMOUS.equals(id)) {
                identity = IDENTITY_ANONYMOUS;
            } else if (IDENTITY_USERNAME.equals(id)) {
                identity = IDENTITY_USERNAME;
            } else if (IDENTITY_X509.equals(id)) {
                identity = IDENTITY_X509;
            } else {
                throw new IllegalStateException(
                        "app.opcua.security.identity must be anonymous, username, or x509 but was " + identity);
            }
            if (isNonePolicy() && !isAnonymous()) {
                throw new IllegalStateException(
                        "app.opcua.security.identity must be anonymous when policy is None");
            }
            if (isUsername()) {
                if (username == null || username.isBlank()) {
                    throw new IllegalStateException(
                            "app.opcua.security.username is required when identity is username");
                }
                boolean hasPassword = password != null && !password.isBlank();
                boolean hasPasswordFile = passwordFile != null && !passwordFile.isBlank();
                if (hasPassword == hasPasswordFile) {
                    throw new IllegalStateException(
                            "app.opcua.security requires exactly one of password or password-file when"
                                    + " identity is username");
                }
                if (hasPasswordFile) {
                    Path path = Path.of(passwordFile).toAbsolutePath().normalize();
                    if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
                        throw new IllegalStateException(
                                "app.opcua.security.password-file must be a readable file: " + path);
                    }
                }
            }
            if (isX509()) {
                if (userCertPath == null
                        || userCertPath.isBlank()
                        || userKeyPath == null
                        || userKeyPath.isBlank()) {
                    throw new IllegalStateException(
                            "app.opcua.security.user-cert-path and user-key-path are required when identity"
                                    + " is x509");
                }
                Path cert = Path.of(userCertPath).toAbsolutePath().normalize();
                Path key = Path.of(userKeyPath).toAbsolutePath().normalize();
                if (!Files.isRegularFile(cert) || !Files.isReadable(cert)) {
                    throw new IllegalStateException(
                            "app.opcua.security.user-cert-path must be a readable file: " + cert);
                }
                if (!Files.isRegularFile(key) || !Files.isReadable(key)) {
                    throw new IllegalStateException(
                            "app.opcua.security.user-key-path must be a readable file: " + key);
                }
            }
        }

        private void requireNonBlankPkiDir() {
            if (pkiDir == null || pkiDir.isBlank()) {
                throw new IllegalStateException("app.opcua.security.pki-dir is required when policy is not None");
            }
        }

        public boolean isNonePolicy() {
            return POLICY_NONE.equalsIgnoreCase(policy == null ? "" : policy.trim());
        }

        public boolean isBasic256Sha256() {
            return POLICY_BASIC256SHA256.equalsIgnoreCase(policy == null ? "" : policy.trim());
        }

        public boolean isSignMode() {
            return MODE_SIGN.equals(mode);
        }

        public boolean isSignAndEncryptMode() {
            return MODE_SIGN_AND_ENCRYPT.equals(mode);
        }

        public boolean isAnonymous() {
            return IDENTITY_ANONYMOUS.equalsIgnoreCase(identity == null ? "" : identity.trim());
        }

        public boolean isUsername() {
            return IDENTITY_USERNAME.equalsIgnoreCase(identity == null ? "" : identity.trim());
        }

        public boolean isX509() {
            return IDENTITY_X509.equalsIgnoreCase(identity == null ? "" : identity.trim());
        }

        public boolean requiresPki() {
            return !isNonePolicy();
        }

        @Override
        public String toString() {
            return "SecurityConfig{policy="
                    + policy
                    + ", mode="
                    + mode
                    + ", identity="
                    + identity
                    + ", pkiDir="
                    + pkiDir
                    + ", applicationUri="
                    + applicationUri
                    + ", username="
                    + username
                    + ", password=****, passwordFile="
                    + passwordFile
                    + ", userCertPath="
                    + userCertPath
                    + ", userKeyPath=****, maxRejectedCerts="
                    + maxRejectedCerts
                    + "}";
        }

        public String getPolicy() {
            return policy;
        }

        public void setPolicy(String policy) {
            this.policy = policy;
        }

        public String getMode() {
            return mode;
        }

        public void setMode(String mode) {
            this.mode = mode;
        }

        public String getIdentity() {
            return identity;
        }

        public void setIdentity(String identity) {
            this.identity = identity;
        }

        public String getPkiDir() {
            return pkiDir;
        }

        public void setPkiDir(String pkiDir) {
            this.pkiDir = pkiDir;
        }

        public String getApplicationUri() {
            return applicationUri;
        }

        public void setApplicationUri(String applicationUri) {
            this.applicationUri = applicationUri;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public String getPasswordFile() {
            return passwordFile;
        }

        public void setPasswordFile(String passwordFile) {
            this.passwordFile = passwordFile;
        }

        public String getUserCertPath() {
            return userCertPath;
        }

        public void setUserCertPath(String userCertPath) {
            this.userCertPath = userCertPath;
        }

        public String getUserKeyPath() {
            return userKeyPath;
        }

        public void setUserKeyPath(String userKeyPath) {
            this.userKeyPath = userKeyPath;
        }

        public int getMaxRejectedCerts() {
            return maxRejectedCerts;
        }

        public void setMaxRejectedCerts(int maxRejectedCerts) {
            this.maxRejectedCerts = maxRejectedCerts;
        }
    }

    public static class TagConfig {
        private String siteId;
        private String lineId;
        private String tagCode;
        private String nodeId;
        private double deadband;
        private boolean writable = true;
        private String protocol = "OPC_UA";
        private String dataType;
        private String endpointUrl;

        public String getSiteId() {
            return siteId;
        }

        public void setSiteId(String siteId) {
            this.siteId = siteId;
        }

        public String getLineId() {
            return lineId;
        }

        public void setLineId(String lineId) {
            this.lineId = lineId;
        }

        public String getTagCode() {
            return tagCode;
        }

        public void setTagCode(String tagCode) {
            this.tagCode = tagCode;
        }

        public String getNodeId() {
            return nodeId;
        }

        public void setNodeId(String nodeId) {
            this.nodeId = nodeId;
        }

        public double getDeadband() {
            return deadband;
        }

        public void setDeadband(double deadband) {
            this.deadband = deadband;
        }

        public boolean isWritable() {
            return writable;
        }

        public void setWritable(boolean writable) {
            this.writable = writable;
        }

        public String getProtocol() {
            return protocol;
        }

        public void setProtocol(String protocol) {
            this.protocol = protocol;
        }

        public String getDataType() {
            return dataType;
        }

        public void setDataType(String dataType) {
            this.dataType = dataType;
        }

        public String getEndpointUrl() {
            return endpointUrl;
        }

        public void setEndpointUrl(String endpointUrl) {
            this.endpointUrl = endpointUrl;
        }
    }
}
