package com.factory.central.logbook;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.TokenHashing;
import com.factory.central.logbook.excel.CatalogXlsxTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.UvMode;
import com.webauthn4j.util.Base64UrlUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M51")
class LogbookRbacIT {

    private static final String VIEWER_PASSWORD = "viewer-m51";
    private static final String OPERATOR_ID = "operator-m51@factory.com";
    private static final String OPERATOR_PASSWORD = "operator-m51";
    private static final String WEBAUTHN_ORIGIN = "http://localhost:3000";
    private static final String WEBAUTHN_RP_ID = "localhost";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    @Container
    static GenericContainer<?> mosquitto = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto-test.conf"),
                    "/mosquitto/config/mosquitto.conf");

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
        registry.add("app.logbook.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
        registry.add("app.logbook.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
        registry.add("app.auth.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
        registry.add("app.auth.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    @Autowired
    private MockMvc springMvc;

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private ActorRepository actorRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private MockMvc adminMvc;
    private MockMvc viewerMvc;
    private MockMvc operatorMvc;
    private MockMvc anonymousMvc;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.update("DELETE FROM actor_webauthn_credentials");
        jdbcTemplate.update("DELETE FROM logbook_credential_enrollment_tokens");
        AuthTestSupport.seedActor(
                actorRepository, passwordEncoder, "viewer-m51@factory.com", "Viewer", ActorRole.VIEWER, VIEWER_PASSWORD);
        AuthTestSupport.seedActor(
                actorRepository,
                passwordEncoder,
                OPERATOR_ID,
                "Operator",
                ActorRole.OPERATOR,
                OPERATOR_PASSWORD);
        Cookie admin = AuthTestSupport.adminSession(springMvc);
        adminMvc = AuthTestSupport.secureMvc(webApplicationContext, admin);
        viewerMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, "viewer-m51@factory.com", VIEWER_PASSWORD));
        operatorMvc = AuthTestSupport.secureMvc(
                webApplicationContext, AuthTestSupport.login(springMvc, OPERATOR_ID, OPERATOR_PASSWORD));
        anonymousMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    void sfM5104RbacEnrollmentTokenFlow() throws Exception {
        viewerMvc.perform(get("/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));

        operatorMvc.perform(post("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
                .andExpect(status().isForbidden());

        MvcResult tokenResult = adminMvc.perform(
                        post("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enrollmentToken").isNotEmpty())
                .andReturn();
        String enrollmentToken =
                objectMapper.readTree(tokenResult.getResponse().getContentAsString()).get("enrollmentToken").asText();
        assertRawTokenNeverStored(enrollmentToken);

        MvcResult options = anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enrollmentToken\":\"" + enrollmentToken + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode optionsBody = objectMapper.readTree(options.getResponse().getContentAsString());
        String challenge = optionsBody.get("challenge").asText();
        assertOpaqueUserHandle(optionsBody.get("user").get("id").asText());

        MvcResult optionsWithStaleCookie = anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/options")
                        .cookie(new Cookie(AuthTestSupport.SESSION_COOKIE, "expired-invalid-session"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enrollmentToken\":\"" + enrollmentToken + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        challenge = objectMapper
                .readTree(optionsWithStaleCookie.getResponse().getContentAsString())
                .get("challenge")
                .asText();

        RegistrationPayload uvAbsent =
                WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
                        challenge, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, UvMode.ABSENT);
        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnRegistrationTestSupport.verifyRequestJson(
                                enrollmentToken, "phone", uvAbsent)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEBAUTHN_USER_VERIFICATION_REQUIRED"));
        assertTokenNotConsumed(enrollmentToken);

        RegistrationPayload wrongOrigin =
                WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
                        challenge, "https://evil.example", WEBAUTHN_RP_ID, UvMode.REQUIRED);
        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnRegistrationTestSupport.verifyRequestJson(
                                enrollmentToken, "phone", wrongOrigin)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEBAUTHN_ORIGIN_MISMATCH"));
        assertTokenNotConsumed(enrollmentToken);

        RegistrationPayload wrongRpId =
                WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
                        challenge, WEBAUTHN_ORIGIN, "wrong.example", UvMode.REQUIRED);
        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnRegistrationTestSupport.verifyRequestJson(
                                enrollmentToken, "phone", wrongRpId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WEBAUTHN_RP_ID_MISMATCH"));
        assertTokenNotConsumed(enrollmentToken);

        RegistrationPayload valid =
                WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
                        challenge, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, UvMode.REQUIRED);
        MvcResult verifyResult = anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnRegistrationTestSupport.verifyRequestJson(
                                enrollmentToken, "phone", valid)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode credentialBody = objectMapper.readTree(verifyResult.getResponse().getContentAsString());
        UUID credentialId = UUID.fromString(credentialBody.get("id").asText());
        assertTokenConsumed(enrollmentToken);
        assertCredentialPersisted(valid);

        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enrollmentToken\":\"" + enrollmentToken + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENROLLMENT_TOKEN_CONSUMED"));
        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnRegistrationTestSupport.verifyRequestJson(
                                enrollmentToken, "phone", valid)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ENROLLMENT_TOKEN_CONSUMED"));

        MvcResult expiredTokenResult = adminMvc.perform(
                        post("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
                .andExpect(status().isCreated())
                .andReturn();
        String expiredToken = objectMapper
                .readTree(expiredTokenResult.getResponse().getContentAsString())
                .get("enrollmentToken")
                .asText();
        expireToken(expiredToken);
        anonymousMvc
                .perform(post("/api/logbook/field/credentials/register/options")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enrollmentToken\":\"" + expiredToken + "\"}"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("ENROLLMENT_TOKEN_EXPIRED"));

        adminMvc.perform(get("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.webauthnCredentials[0].id").value(credentialId.toString()));

        adminMvc.perform(delete("/api/logbook/admin/actors/"
                        + OPERATOR_ID
                        + "/field-credentials/"
                        + credentialId))
                .andExpect(status().isNoContent());

        adminMvc.perform(get("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.webauthnCredentials").isEmpty());

        importCatalogAsAdmin();
        UUID qrToken = extractQrToken();
        viewerMvc.perform(get("/api/logbook/equipment/by-qr/" + qrToken)).andExpect(status().isOk());

        byte[] huge = new byte[6 * 1024 * 1024];
        MockMultipartFile hugeFile =
                new MockMultipartFile("file", "big.xlsx", "application/octet-stream", huge);
        anonymousMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(hugeFile)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        viewerMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(hugeFile)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isForbidden());
    }

    private void assertRawTokenNeverStored(String enrollmentToken) {
        String hash = TokenHashing.sha256Hex(enrollmentToken);
        Integer rows = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM logbook_credential_enrollment_tokens WHERE token_hash = ?",
                Integer.class,
                hash);
        assertThat(rows).isEqualTo(1);
        Integer leaked = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM logbook_credential_enrollment_tokens WHERE token_hash LIKE ?",
                Integer.class,
                "%" + enrollmentToken.substring(0, 8) + "%");
        assertThat(leaked).isZero();
        assertThat(hash).isNotEqualTo(enrollmentToken);
    }

    private void assertOpaqueUserHandle(String userIdBase64Url) {
        byte[] userHandle = Base64UrlUtil.decode(userIdBase64Url);
        assertThat(userHandle).hasSize(32);
        String decoded = new String(userHandle, StandardCharsets.UTF_8);
        assertThat(decoded).doesNotContain(OPERATOR_ID);
        assertThat(decoded).doesNotContain("Operator");
    }

    private void assertTokenNotConsumed(String enrollmentToken) {
        assertThat(tokenConsumedAt(enrollmentToken)).isNull();
    }

    private void assertTokenConsumed(String enrollmentToken) {
        assertThat(tokenConsumedAt(enrollmentToken)).isNotNull();
    }

    private Instant tokenConsumedAt(String enrollmentToken) {
        String hash = TokenHashing.sha256Hex(enrollmentToken);
        return jdbcTemplate.queryForObject(
                "SELECT consumed_at FROM logbook_credential_enrollment_tokens WHERE token_hash = ?",
                Instant.class,
                hash);
    }

    private void assertCredentialPersisted(RegistrationPayload payload) {
        Long signCount = jdbcTemplate.queryForObject(
                "SELECT sign_count FROM actor_webauthn_credentials WHERE actor_id = ?",
                Long.class,
                OPERATOR_ID);
        assertThat(signCount).isZero();
        Integer handleLen = jdbcTemplate.queryForObject(
                "SELECT octet_length(user_handle) FROM actor_webauthn_credentials WHERE actor_id = ?",
                Integer.class,
                OPERATOR_ID);
        assertThat(handleLen).isEqualTo(32);
        byte[] storedId = jdbcTemplate.queryForObject(
                "SELECT credential_id FROM actor_webauthn_credentials WHERE actor_id = ?",
                byte[].class,
                OPERATOR_ID);
        assertThat(storedId).isEqualTo(payload.credentialId());
    }

    private void expireToken(String enrollmentToken) {
        String hash = TokenHashing.sha256Hex(enrollmentToken);
        jdbcTemplate.update(
                """
                UPDATE logbook_credential_enrollment_tokens
                SET created_at = now() - interval '2 hours',
                    expires_at = now() - interval '1 hour',
                    challenge_expires_at = now() - interval '1 hour'
                WHERE token_hash = ?
                """,
                hash);
    }

    private void importCatalogAsAdmin() throws Exception {
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(
                List.of(new String[][] {{"EQ-RBAC", "Area", "P1", "u", "0", "1"}}));
        adminMvc.perform(multipart("/api/logbook/admin/catalog/import")
                        .file(file)
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01"))
                .andExpect(status().isOk());
    }

    private UUID extractQrToken() throws Exception {
        MvcResult list = adminMvc.perform(get("/api/logbook/admin/equipment?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(list.getResponse().getContentAsString());
        for (JsonNode node : body) {
            if ("EQ-RBAC".equals(node.get("businessId").asText())) {
                return UUID.fromString(node.get("qrToken").asText());
            }
        }
        throw new IllegalStateException("QR token missing");
    }
}