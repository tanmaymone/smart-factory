package com.factory.central.access.biometric;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.biometric.support.BiometricConsoleTestSupport;
import com.factory.central.access.biometric.support.FaceBiometricTestBeans;
import com.factory.central.access.biometric.support.InMemoryBiometricObjectStorage;
import com.factory.central.access.biometric.support.RecordingFaceMatchClient;
import com.factory.central.access.biometric.support.RecordingFaceMatchClient.Mode;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.charset.StandardCharsets;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FaceBiometricTestBeans.class)
@Tag("TC2")
class ConsoleFaceBiometricIT {

  private static final String OPERATOR_ID = "face-console@factory.com";
  private static final String OPERATOR_PASSWORD = "face-console-pass";
  private static final String WEBAUTHN_ORIGIN = "https://sf.local";
  private static final String WEBAUTHN_RP_ID = "sf.local";

  @Container
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
          TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres"))
      .withDatabaseName("smart_factory")
      .withUsername("smartfactory")
      .withPassword("smartfactory");

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
    registry.add("spring.datasource.username", postgres::getUsername);
    registry.add("spring.datasource.password", postgres::getPassword);
    registry.add("app.auth.public-base-url", () -> WEBAUTHN_ORIGIN);
    registry.add("app.auth.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
    registry.add("app.auth.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
    registry.add("app.logbook.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
    registry.add("app.logbook.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
    registry.add("app.auth.face.verify-url", () -> "http://face-stub.test/match");
    registry.add("app.auth.biometric-object.endpoint", () -> "");
    AuthTestSupport.registerBootstrapAdmin(registry);
  }

  @Autowired
  private WebApplicationContext webApplicationContext;

  @Autowired
  private PasswordEncoder passwordEncoder;

  @Autowired
  private com.factory.central.access.ActorRepository actorRepository;

  @Autowired
  private JdbcTemplate jdbcTemplate;

  @Autowired
  private ObjectMapper objectMapper;

  @Autowired
  private DataSource dataSource;

  @Autowired
  private BiometricChallengeStore challengeStore;

  private MockMvc adminMvc;
  private MockMvc anonymousMvc;

  @BeforeEach
  void setUp() throws Exception {
    FaceBiometricTestBeans.RECORDING_FACE_CLIENT.reset();
    FaceBiometricTestBeans.IN_MEMORY_STORAGE.reset();
    anonymousMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
        .apply(SecurityMockMvcConfigurers.springSecurity())
        .build();
    adminMvc = AuthTestSupport.secureMvc(webApplicationContext, AuthTestSupport.adminSession(anonymousMvc));
    if (!actorRepository.existsById(OPERATOR_ID)) {
      AuthTestSupport.seedActor(
          actorRepository,
          passwordEncoder,
          OPERATOR_ID,
          "Face Console Operator",
          com.factory.central.access.ActorRole.OPERATOR,
          OPERATOR_PASSWORD);
    }
    jdbcTemplate.update("UPDATE actors SET enabled = true WHERE actor_id = ?", OPERATOR_ID);
    jdbcTemplate.update("DELETE FROM actor_face_reference WHERE actor_id = ?", OPERATOR_ID);
    BiometricConsoleTestSupport.enrollConsoleFace(adminMvc, anonymousMvc, objectMapper, OPERATOR_ID);
  }

  @Test
  void faceEnrollAndRevokeObjectIoOutsideDbTransaction() throws Exception {
    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    jdbcTemplate.update("DELETE FROM actor_face_reference WHERE actor_id = ?", OPERATOR_ID);
    BiometricConsoleTestSupport.enrollConsoleFace(adminMvc, anonymousMvc, objectMapper, OPERATOR_ID);
    String objectKey = jdbcTemplate.queryForObject(
        "SELECT object_key FROM actor_face_reference WHERE actor_id = ?", String.class, OPERATOR_ID);
    assertThat(FaceBiometricTestBeans.IN_MEMORY_STORAGE.contains(objectKey)).isTrue();
    adminMvc
        .perform(delete("/api/access/actors/" + OPERATOR_ID + "/biometric/face"))
        .andExpect(status().isNoContent());
    assertThat(FaceBiometricTestBeans.IN_MEMORY_STORAGE.contains(objectKey)).isFalse();
  }

  @Test
  void happyPathFaceLoginOutsideTransactionAndNoExtraPoolUse() throws Exception {
    int baseline = activeConnections();
    int sessionsBefore = sessionCount(OPERATOR_ID);
    String challengeId = BiometricConsoleTestSupport.issueFaceLoginChallenge(anonymousMvc, objectMapper, OPERATOR_ID);

    InMemoryBiometricObjectStorage.expectedHikariActiveCount = baseline;
    InMemoryBiometricObjectStorage.hikariActiveConnections = this::activeConnections;
    MvcResult verify = BiometricConsoleTestSupport.faceVerify(anonymousMvc, challengeId, BiometricConsoleTestSupport.FACE_IMAGE);
    assertThat(verify.getResponse().getStatus()).isEqualTo(200);

    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    assertThat(FaceBiometricTestBeans.RECORDING_FACE_CLIENT.similarityInvokedOutsideTransaction())
        .isTrue();
    assertThat(activeConnections()).isEqualTo(baseline);
    assertThat(findSessionCookie(verify)).isNotNull();
    assertThat(sessionCount(OPERATOR_ID)).isEqualTo(sessionsBefore + 1);
    Integer faceSessions = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM auth_sessions WHERE actor_id = ? AND login_method = 'FACE' AND revoked_at IS NULL",
        Integer.class,
        OPERATOR_ID);
    assertThat(faceSessions).isGreaterThanOrEqualTo(1);
  }

  @Test
  void challengeKindEnforcement() throws Exception {
    enrollWebAuthnConsole();
    MvcResult webauthnChallenge = anonymousMvc
        .perform(post("/api/auth/webauthn/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isOk())
        .andReturn();
    String webauthnChallengeId = objectMapper
        .readTree(webauthnChallenge.getResponse().getContentAsString())
        .get("challengeId")
        .asText();

    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", webauthnChallengeId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("FACE_CHALLENGE_MISMATCH"));

    String missingId = UUID.randomUUID().toString();
    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", missingId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("FACE_CHALLENGE_MISSING"));
  }

  @Test
  void faceChallengeFailFastDoesNotGrowStore() throws Exception {
    int before = challengeStore.pendingChallengeCount();
    String missingActor = "missing-face@" + UUID.randomUUID() + ".com";

    anonymousMvc
        .perform(post("/api/auth/face/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + missingActor + "\"}"))
        .andExpect(status().isUnauthorized());
    assertThat(challengeStore.pendingChallengeCount()).isEqualTo(before);

    jdbcTemplate.update("UPDATE actors SET enabled = false WHERE actor_id = ?", OPERATOR_ID);
    anonymousMvc
        .perform(post("/api/auth/face/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    assertThat(challengeStore.pendingChallengeCount()).isEqualTo(before);

    jdbcTemplate.update("UPDATE actors SET enabled = true WHERE actor_id = ?", OPERATOR_ID);
    jdbcTemplate.update("DELETE FROM actor_face_reference WHERE actor_id = ?", OPERATOR_ID);
    anonymousMvc
        .perform(post("/api/auth/face/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FACE_REFERENCE_MISSING"));
    assertThat(challengeStore.pendingChallengeCount()).isEqualTo(before);
  }

  @Test
  void step2To3DeletedReferenceBeforeGetIsForbidden() throws Exception {
    String challengeId = BiometricConsoleTestSupport.issueFaceLoginChallenge(anonymousMvc, objectMapper, OPERATOR_ID);
    String objectKey = jdbcTemplate.queryForObject(
        "SELECT object_key FROM actor_face_reference WHERE actor_id = ?", String.class, OPERATOR_ID);
    jdbcTemplate.update("DELETE FROM actor_face_reference WHERE actor_id = ?", OPERATOR_ID);
    FaceBiometricTestBeans.IN_MEMORY_STORAGE.deleteObject(objectKey);
    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", challengeId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FACE_REFERENCE_MISSING"));
  }

  @Test
  void step2To3MissingObjectIsForbiddenNotServiceUnavailable() throws Exception {
    String objectKey = jdbcTemplate.queryForObject(
        "SELECT object_key FROM actor_face_reference WHERE actor_id = ?", String.class, OPERATOR_ID);
    String challengeId = BiometricConsoleTestSupport.issueFaceLoginChallenge(anonymousMvc, objectMapper, OPERATOR_ID);
    FaceBiometricTestBeans.IN_MEMORY_STORAGE.deleteObject(objectKey);
    int sessionsBefore = sessionCount(OPERATOR_ID);
    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", challengeId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FACE_REFERENCE_MISSING"));
    assertThat(sessionCount(OPERATOR_ID)).isEqualTo(sessionsBefore);
  }

  @Test
  void step3To4ToctouRevokesMint() throws Exception {
    String challengeId = BiometricConsoleTestSupport.issueFaceLoginChallenge(anonymousMvc, objectMapper, OPERATOR_ID);
    int sessionsBefore = sessionCount(OPERATOR_ID);
    FaceBiometricTestBeans.RECORDING_FACE_CLIENT.setOnSimilarity(() ->
        jdbcTemplate.update("DELETE FROM actor_face_reference WHERE actor_id = ?", OPERATOR_ID));
    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", challengeId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FACE_REFERENCE_MISSING"));
    assertThat(sessionCount(OPERATOR_ID)).isEqualTo(sessionsBefore);

    BiometricConsoleTestSupport.enrollConsoleFace(adminMvc, anonymousMvc, objectMapper, OPERATOR_ID);
    challengeId = BiometricConsoleTestSupport.issueFaceLoginChallenge(anonymousMvc, objectMapper, OPERATOR_ID);
    FaceBiometricTestBeans.RECORDING_FACE_CLIENT.setOnSimilarity(() ->
        jdbcTemplate.update("UPDATE actors SET enabled = false WHERE actor_id = ?", OPERATOR_ID));
    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", challengeId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    assertThat(sessionCount(OPERATOR_ID)).isEqualTo(sessionsBefore);
  }

  @Test
  void belowThresholdOmitsScoreAndTimeoutRestoresPool() throws Exception {
    int baseline = activeConnections();
    FaceBiometricTestBeans.RECORDING_FACE_CLIENT.setMode(Mode.BELOW_THRESHOLD);
    String challengeId = BiometricConsoleTestSupport.issueFaceLoginChallenge(anonymousMvc, objectMapper, OPERATOR_ID);
    int sessionsBefore = sessionCount(OPERATOR_ID);
    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", challengeId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("FACE_BELOW_THRESHOLD"))
        .andExpect(jsonPath("$.score").doesNotExist());
    assertThat(sessionCount(OPERATOR_ID)).isEqualTo(sessionsBefore);

    FaceBiometricTestBeans.RECORDING_FACE_CLIENT.reset();
    FaceBiometricTestBeans.RECORDING_FACE_CLIENT.setMode(Mode.TIMEOUT);
    challengeId = BiometricConsoleTestSupport.issueFaceLoginChallenge(anonymousMvc, objectMapper, OPERATOR_ID);
    anonymousMvc
        .perform(multipart("/api/auth/face/verify")
            .file(new MockMultipartFile("image", "p.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("challengeId", challengeId.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("FACE_PROVIDER_TIMEOUT"));
    assertThat(sessionCount(OPERATOR_ID)).isEqualTo(sessionsBefore);
    assertThat(activeConnections()).isEqualTo(baseline);
  }

  private RegistrationPayload enrollWebAuthnConsole() throws Exception {
    MvcResult tokenResult = adminMvc
        .perform(post("/api/access/actors/" + OPERATOR_ID + "/biometric/enrollment-tokens")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"purpose\":\"WEBAUTHN\",\"target\":\"CONSOLE\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    String enrollmentToken = objectMapper
        .readTree(tokenResult.getResponse().getContentAsString())
        .get("enrollmentToken")
        .asText();
    MvcResult options = anonymousMvc
        .perform(post("/api/auth/enroll/webauthn/options")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enrollmentToken\":\"" + enrollmentToken + "\"}"))
        .andExpect(status().isOk())
        .andReturn();
    String challenge =
        objectMapper.readTree(options.getResponse().getContentAsString()).get("challenge").asText();
    RegistrationPayload payload = WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
        challenge, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, WebAuthnRegistrationTestSupport.UvMode.REQUIRED);
    anonymousMvc
        .perform(post("/api/auth/enroll/webauthn/verify")
            .contentType(MediaType.APPLICATION_JSON)
            .content(WebAuthnRegistrationTestSupport.verifyRequestJson(enrollmentToken, "laptop", payload)))
        .andExpect(status().isOk());
    return payload;
  }

  private int sessionCount(String actorId) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM auth_sessions WHERE actor_id = ? AND revoked_at IS NULL", Integer.class, actorId);
  }

  private int activeConnections() {
    if (dataSource instanceof HikariDataSource hikari && hikari.getHikariPoolMXBean() != null) {
      return hikari.getHikariPoolMXBean().getActiveConnections();
    }
    return 0;
  }

  private static Cookie findSessionCookie(MvcResult result) {
    for (Cookie cookie : result.getResponse().getCookies()) {
      if (AuthTestSupport.SESSION_COOKIE.equals(cookie.getName())) {
        return cookie;
      }
    }
    return null;
  }
}