package com.factory.central.access.biometric;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.CentralBackendApplication;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.biometric.support.BiometricConsoleTestSupport;
import com.factory.central.access.biometric.support.FaceBiometricTestBeans;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import com.factory.central.access.AuthProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import java.nio.charset.StandardCharsets;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Import(FaceBiometricTestBeans.class)
@Tag("TC3")
class ConsoleBiometricRegressionIT {

  private static final String OPERATOR_ID = "regression-op@factory.com";
  private static final String OPERATOR_PASSWORD = "regression-op-pass";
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
  private AuthProperties authProperties;

  private MockMvc anonymousMvc;
  private MockMvc adminMvc;

  @BeforeEach
  void seedOperator() throws Exception {
    anonymousMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
        .apply(SecurityMockMvcConfigurers.springSecurity())
        .build();
    adminMvc = AuthTestSupport.secureMvc(webApplicationContext, AuthTestSupport.adminSession(anonymousMvc));
    if (!actorRepository.existsById(OPERATOR_ID)) {
      AuthTestSupport.seedActor(
          actorRepository,
          passwordEncoder,
          OPERATOR_ID,
          "Regression Operator",
          com.factory.central.access.ActorRole.OPERATOR,
          OPERATOR_PASSWORD);
    }
    jdbcTemplate.update("UPDATE actors SET enabled = true WHERE actor_id = ?", OPERATOR_ID);
    jdbcTemplate.update("DELETE FROM actor_webauthn_credentials WHERE actor_id = ?", OPERATOR_ID);
    jdbcTemplate.update("DELETE FROM actor_face_reference WHERE actor_id = ?", OPERATOR_ID);
  }

  @Test
  void legacyHeadersStayUnauthorizedOnCommands() throws Exception {
    anonymousMvc
        .perform(post("/api/commands")
            .header("X-Setup-Token", "legacy")
            .header("X-Actor-Id", "operator@x.com")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                "{\"siteId\":\"s1\",\"lineId\":\"l1\",\"tagCode\":\"t1\",\"value\":1,\"reason\":\"x\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
  }

  @Test
  void modulithBoundariesVerify() {
    ApplicationModules.of(CentralBackendApplication.class).verify();
  }

  @Test
  void bootstrapAdminPasswordLoginAfterWebAuthnEnroll() throws Exception {
    enrollConsoleWebAuthn(AuthTestSupport.ADMIN_ID);
    anonymousMvc
        .perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"actorId":"%s","password":"%s"}
                """
                    .formatted(AuthTestSupport.ADMIN_ID, AuthTestSupport.ADMIN_PASSWORD)))
        .andExpect(status().isOk());
  }

  @Test
  void enrolledOperatorPasswordLoginDisabled() throws Exception {
    enrollConsoleWebAuthn(OPERATOR_ID);
    anonymousMvc
        .perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"actorId":"%s","password":"%s"}
                """
                    .formatted(OPERATOR_ID, OPERATOR_PASSWORD)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("PASSWORD_LOGIN_DISABLED"));
  }

  @Test
  void disabledActorPrecedenceOverPasswordLoginDisabled() throws Exception {
    enrollConsoleWebAuthn(OPERATOR_ID);
    jdbcTemplate.update("UPDATE actors SET enabled = false WHERE actor_id = ?", OPERATOR_ID);
    anonymousMvc
        .perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {"actorId":"%s","password":"%s"}
                """
                    .formatted(OPERATOR_ID, OPERATOR_PASSWORD)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
    anonymousMvc
        .perform(post("/api/auth/login/methods")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
  }

  @Test
  void legacyM5FieldEnrollmentTokenIssuesFieldWebAuthnUrl() throws Exception {
    MvcResult tokenResult = adminMvc
        .perform(post("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
        .andExpect(status().isCreated())
        .andReturn();
    String enrollmentUrl = objectMapper
        .readTree(tokenResult.getResponse().getContentAsString())
        .get("enrollmentUrl")
        .asText();
    assertThat(enrollmentUrl).contains("/round/sign-in?enroll=");
    String token = objectMapper
        .readTree(tokenResult.getResponse().getContentAsString())
        .get("enrollmentToken")
        .asText();
    anonymousMvc
        .perform(post("/api/auth/enroll/inspect")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enrollmentToken\":\"" + token + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.purpose").value("WEBAUTHN"));
  }

  @Test
  void enrollInspectFaceTokenUnavailableWhenProviderDisabled() throws Exception {
    MvcResult tokenResult = adminMvc
        .perform(post("/api/access/actors/" + OPERATOR_ID + "/biometric/enrollment-tokens")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"purpose\":\"FACE\",\"target\":\"CONSOLE\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    String token = objectMapper
        .readTree(tokenResult.getResponse().getContentAsString())
        .get("enrollmentToken")
        .asText();
    String originalVerifyUrl = authProperties.getFace().getVerifyUrl();
    ReflectionTestUtils.setField(authProperties.getFace(), "verifyUrl", "");
    try {
      anonymousMvc
          .perform(post("/api/auth/enroll/inspect")
              .contentType(MediaType.APPLICATION_JSON)
              .content("{\"enrollmentToken\":\"" + token + "\"}"))
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.code").value("FACE_PROVIDER_UNAVAILABLE"));
    } finally {
      ReflectionTestUtils.setField(authProperties.getFace(), "verifyUrl", originalVerifyUrl);
    }
  }

  @Test
  void enrollInspectDisabledActorForbidden() throws Exception {
    MvcResult tokenResult = adminMvc
        .perform(post("/api/access/actors/" + OPERATOR_ID + "/biometric/enrollment-tokens")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"purpose\":\"WEBAUTHN\",\"target\":\"CONSOLE\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    String token = objectMapper
        .readTree(tokenResult.getResponse().getContentAsString())
        .get("enrollmentToken")
        .asText();
    jdbcTemplate.update("UPDATE actors SET enabled = false WHERE actor_id = ?", OPERATOR_ID);
    anonymousMvc
        .perform(post("/api/auth/enroll/inspect")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enrollmentToken\":\"" + token + "\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
  }

  @Test
  void enrollmentTokenPurposeMismatchAndRevoked() throws Exception {
    MvcResult webauthnToken = adminMvc
        .perform(post("/api/access/actors/" + OPERATOR_ID + "/biometric/enrollment-tokens")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"purpose\":\"WEBAUTHN\",\"target\":\"CONSOLE\"}"))
        .andExpect(status().isCreated())
        .andReturn();
    String token = objectMapper
        .readTree(webauthnToken.getResponse().getContentAsString())
        .get("enrollmentToken")
        .asText();
    anonymousMvc
        .perform(multipart("/api/auth/enroll/face")
            .file(new MockMultipartFile("image", "f.jpg", "image/jpeg", BiometricConsoleTestSupport.FACE_IMAGE))
            .part(new MockPart("enrollmentToken", token.getBytes(StandardCharsets.UTF_8))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("ENROLLMENT_TOKEN_PURPOSE_MISMATCH"));

    UUID tokenId = UUID.fromString(objectMapper
        .readTree(webauthnToken.getResponse().getContentAsString())
        .get("id")
        .asText());
    adminMvc
        .perform(delete("/api/access/actors/" + OPERATOR_ID + "/biometric/enrollment-tokens/" + tokenId))
        .andExpect(status().isNoContent());
    anonymousMvc
        .perform(post("/api/auth/enroll/inspect")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enrollmentToken\":\"" + token + "\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("ENROLLMENT_TOKEN_REVOKED"));
  }

  @Test
  void concurrentDoubleEnrollOnlyOneSucceeds() throws Exception {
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
  String body = WebAuthnRegistrationTestSupport.verifyRequestJson(enrollmentToken, "phone-a", payload);

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    AtomicInteger created = new AtomicInteger();
    AtomicInteger failed = new AtomicInteger();
    try {
      Future<?> first = pool.submit(() -> {
        try {
          start.await();
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
          return null;
        }
        try {
          anonymousMvc
              .perform(post("/api/auth/enroll/webauthn/verify")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(body))
              .andExpect(result -> {
                int code = result.getResponse().getStatus();
                if (code == 200) {
                  created.incrementAndGet();
                } else {
                  failed.incrementAndGet();
                }
              });
        } catch (Exception ex) {
          failed.incrementAndGet();
        }
        return null;
      });
      Future<?> second = pool.submit(() -> {
        try {
          start.await();
        } catch (InterruptedException ex) {
          Thread.currentThread().interrupt();
          return null;
        }
        try {
          anonymousMvc
              .perform(post("/api/auth/enroll/webauthn/verify")
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      WebAuthnRegistrationTestSupport.verifyRequestJson(
                          enrollmentToken, "phone-b", payload)))
              .andExpect(result -> {
                int code = result.getResponse().getStatus();
                if (code == 200) {
                  created.incrementAndGet();
                } else {
                  failed.incrementAndGet();
                }
              });
        } catch (Exception ex) {
          failed.incrementAndGet();
        }
        return null;
      });
      start.countDown();
      first.get();
      second.get();
    } finally {
      pool.shutdownNow();
    }
    assertThat(created.get()).isEqualTo(1);
    assertThat(failed.get()).isEqualTo(1);
  }

  @Test
  void postRevokeWebAuthnAndFaceVerifyFail() throws Exception {
    enrollConsoleWebAuthn(OPERATOR_ID);
    BiometricConsoleTestSupport.enrollConsoleFace(adminMvc, anonymousMvc, objectMapper, OPERATOR_ID);
    JsonNode list = objectMapper.readTree(adminMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                "/api/access/actors/" + OPERATOR_ID + "/biometric/credentials"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString());
    UUID credentialId = UUID.fromString(list.get("webauthn").get(0).get("id").asText());
    adminMvc
        .perform(delete("/api/access/actors/" + OPERATOR_ID + "/biometric/credentials/" + credentialId))
        .andExpect(status().isNoContent());
    adminMvc
        .perform(delete("/api/access/actors/" + OPERATOR_ID + "/biometric/face"))
        .andExpect(status().isNoContent());

    long auditBefore = auditFieldCredentialCount();
    adminMvc
        .perform(delete("/api/access/actors/" + OPERATOR_ID + "/biometric/credentials/" + credentialId))
        .andExpect(status().isNotFound());
    assertThat(auditFieldCredentialCount()).isEqualTo(auditBefore);

    anonymousMvc
        .perform(post("/api/auth/webauthn/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("WEBAUTHN_CREDENTIAL_UNKNOWN"));

    anonymousMvc
        .perform(post("/api/auth/face/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FACE_REFERENCE_MISSING"));
  }

  @Test
  void operatorForbiddenOnBiometricAdminRoutes() throws Exception {
    MockMvc operatorMvc = AuthTestSupport.secureMvc(
        webApplicationContext, AuthTestSupport.login(anonymousMvc, OPERATOR_ID, OPERATOR_PASSWORD));
    operatorMvc
        .perform(post("/api/access/actors/" + OPERATOR_ID + "/biometric/enrollment-tokens")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"purpose\":\"WEBAUTHN\",\"target\":\"CONSOLE\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
  }

  @Test
  void revokeViaAccessApiAppendsLogbookAuditRow() throws Exception {
    enrollConsoleWebAuthn(OPERATOR_ID);
    JsonNode list = objectMapper.readTree(adminMvc
        .perform(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(
                "/api/access/actors/" + OPERATOR_ID + "/biometric/credentials"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString());
    UUID credentialId = UUID.fromString(list.get("webauthn").get(0).get("id").asText());
    long before = auditFieldCredentialCount();
    adminMvc
        .perform(delete("/api/access/actors/" + OPERATOR_ID + "/biometric/credentials/" + credentialId))
        .andExpect(status().isNoContent());
    assertThat(auditFieldCredentialCount()).isEqualTo(before + 1);
    String kind = jdbcTemplate.queryForObject(
        "SELECT kind FROM logbook_audit_events ORDER BY occurred_at DESC, id DESC LIMIT 1",
        String.class);
    assertThat(kind).isEqualTo("field_credential");
    String action = jdbcTemplate.queryForObject(
        "SELECT action FROM logbook_audit_events WHERE kind = 'field_credential' ORDER BY occurred_at DESC, id DESC LIMIT 1",
        String.class);
    assertThat(action).isEqualTo("CREDENTIAL_REVOKED");
  }

  private long auditFieldCredentialCount() {
    Long count = jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM logbook_audit_events WHERE kind = 'field_credential'", Long.class);
    return count == null ? 0 : count;
  }

  private RegistrationPayload enrollConsoleWebAuthn(String actorId) throws Exception {
    MvcResult tokenResult = adminMvc
        .perform(post("/api/access/actors/" + actorId + "/biometric/enrollment-tokens")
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
}