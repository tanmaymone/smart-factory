package com.factory.central.access.biometric;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.biometric.support.BiometricConsoleTestSupport;
import com.factory.central.access.biometric.support.FaceBiometricTestBeans;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
class ConsoleBiometricFaceDisabledIT {

  private static final String OPERATOR_ID = "face-disabled@factory.com";
  private static final String OPERATOR_PASSWORD = "face-disabled-pass";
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
    registry.add("app.auth.face.verify-url", () -> "");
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
  private ObjectMapper objectMapper;

  @Autowired
  private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

  private MockMvc adminMvc;
  private MockMvc anonymousMvc;

  @BeforeEach
  void setUp() throws Exception {
    anonymousMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
        .apply(SecurityMockMvcConfigurers.springSecurity())
        .build();
    adminMvc = AuthTestSupport.secureMvc(webApplicationContext, AuthTestSupport.adminSession(anonymousMvc));
    if (!actorRepository.existsById(OPERATOR_ID)) {
      AuthTestSupport.seedActor(
          actorRepository,
          passwordEncoder,
          OPERATOR_ID,
          "Face Disabled Operator",
          com.factory.central.access.ActorRole.OPERATOR,
          OPERATOR_PASSWORD);
    }
  }

  @Test
  void faceDisabledLockoutGuards() throws Exception {
    enrollConsoleWebAuthn();
    seedFaceReference(OPERATOR_ID);

    anonymousMvc
        .perform(post("/api/auth/login/methods")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.methods").isArray())
        .andExpect(jsonPath("$.methods[?(@ == 'WEBAUTHN')]").exists())
        .andExpect(jsonPath("$.methods[?(@ == 'FACE')]").doesNotExist());

    String faceOnlyId = "face-only-disabled@factory.com";
    if (!actorRepository.existsById(faceOnlyId)) {
      AuthTestSupport.seedActor(
          actorRepository,
          passwordEncoder,
          faceOnlyId,
          "Face Only",
          com.factory.central.access.ActorRole.OPERATOR,
          "face-only-pass");
    }
    seedFaceReference(faceOnlyId);
    anonymousMvc
        .perform(post("/api/auth/login")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + faceOnlyId + "\",\"password\":\"face-only-pass\"}"))
        .andExpect(status().isOk());
  }

  @Test
  void enrollInspectFaceTokenReturns503WhenProviderDisabled() throws Exception {
    adminMvc
        .perform(post("/api/access/actors/" + OPERATOR_ID + "/biometric/enrollment-tokens")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"purpose\":\"FACE\",\"target\":\"CONSOLE\"}"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(jsonPath("$.code").value("FACE_PROVIDER_UNAVAILABLE"));
  }

  private void seedFaceReference(String actorId) {
    String objectKey = "biometric/face/" + actorId + "/seed.jpg";
    FaceBiometricTestBeans.IN_MEMORY_STORAGE.putObject(
        objectKey, BiometricConsoleTestSupport.FACE_IMAGE, "image/jpeg");
    jdbcTemplate.update("DELETE FROM actor_face_reference WHERE actor_id = ?", actorId);
    jdbcTemplate.update(
        """
        INSERT INTO actor_face_reference (actor_id, object_key, content_type, sha256_hex, updated_by, updated_at)
        VALUES (?, ?, 'image/jpeg', 'abc', ?, now())
        """,
        actorId,
        objectKey,
        AuthTestSupport.ADMIN_ID);
  }

  private void enrollConsoleWebAuthn() throws Exception {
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
  }
}