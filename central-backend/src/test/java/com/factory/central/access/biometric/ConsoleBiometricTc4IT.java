package com.factory.central.access.biometric;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.command.CommandAuditJdbcRepository;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers;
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
@Tag("TC4")
class ConsoleBiometricTc4IT {

  private static final String OPERATOR_ID = "tc4-op@factory.com";
  private static final String OPERATOR_PASSWORD = "tc4-op-pass";
  private static final String WEBAUTHN_ORIGIN = "https://sf.local";
  private static final String WEBAUTHN_RP_ID = "sf.local";

  @Container
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
          TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres"))
      .withDatabaseName("smart_factory")
      .withUsername("smartfactory")
      .withPassword("smartfactory");

  @Container
  static GenericContainer<?> mosquitto = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
      .withExposedPorts(1883)
      .withCopyFileToContainer(
          MountableFile.forClasspathResource("mosquitto-test.conf"), "/mosquitto/config/mosquitto.conf");

  @DynamicPropertySource
  static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(postgres.getJdbcUrl()));
    registry.add("spring.datasource.username", postgres::getUsername);
    registry.add("spring.datasource.password", postgres::getPassword);
    registry.add(
        "app.mqtt.broker-url",
        () -> "tcp://" + mosquitto.getHost() + ":" + mosquitto.getMappedPort(1883));
    registry.add("app.mqtt.client-id", () -> "tc4-console-bio-" + UUID.randomUUID());
    registry.add("app.auth.public-base-url", () -> WEBAUTHN_ORIGIN);
    registry.add("app.auth.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
    registry.add("app.auth.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
    registry.add("app.logbook.webauthn.rp-id", () -> WEBAUTHN_RP_ID);
    registry.add("app.logbook.webauthn.allowed-origins", () -> WEBAUTHN_ORIGIN);
    AuthTestSupport.registerBootstrapAdmin(registry);
    AuthTestSupport.registerBootstrapEdgeTokens(registry);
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
  private CommandAuditJdbcRepository auditLogRepository;

  private MockMvc anonymousMvc;
  private MockMvc adminMvc;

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
          "TC4 Operator",
          com.factory.central.access.ActorRole.OPERATOR,
          OPERATOR_PASSWORD);
    }
  }

  @Test
  void fieldVerifyEmitsSessionAndRoundStepUpCookies() throws Exception {
    RegistrationPayload fieldCredential = enrollFieldWebAuthn();
    MvcResult challenge = anonymousMvc
        .perform(post("/api/logbook/field/auth/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isOk())
        .andReturn();
    JsonNode challengeBody = objectMapper.readTree(challenge.getResponse().getContentAsString());
    AssertionPayload assertion = WebAuthnAssertionTestSupport.buildGet(
        fieldCredential,
        challengeBody.get("challenge").asText(),
        WEBAUTHN_ORIGIN,
        WEBAUTHN_RP_ID,
        1,
        UvMode.REQUIRED,
        false);
    MvcResult verify = anonymousMvc
        .perform(post("/api/logbook/field/auth/verify")
            .contentType(MediaType.APPLICATION_JSON)
            .content(WebAuthnAssertionTestSupport.verifyRequestJson(
                challengeBody.get("challengeId").asText(), assertion, null)))
        .andExpect(status().isOk())
        .andReturn();
    assertThat(findCookie(verify, AuthTestSupport.SESSION_COOKIE)).isNotNull();
    assertThat(findCookie(verify, "SF_ROUND_STEPUP")).isNotNull();
  }

  @Test
  void consoleWebAuthnOperatorCommandUsesSessionActorNotBodySpoof() throws Exception {
    RegistrationPayload credential = enrollConsoleWebAuthn();
    MvcResult challengeResult = anonymousMvc
        .perform(post("/api/auth/webauthn/challenge")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
        .andExpect(status().isOk())
        .andReturn();
    JsonNode challengeBody = objectMapper.readTree(challengeResult.getResponse().getContentAsString());
    AssertionPayload assertion = WebAuthnAssertionTestSupport.buildGet(
        credential,
        challengeBody.get("challenge").asText(),
        WEBAUTHN_ORIGIN,
        WEBAUTHN_RP_ID,
        1,
        UvMode.REQUIRED,
        false);
    MvcResult verifyResult = anonymousMvc
        .perform(post("/api/auth/webauthn/verify")
            .contentType(MediaType.APPLICATION_JSON)
            .content(WebAuthnAssertionTestSupport.verifyRequestJson(
                challengeBody.get("challengeId").asText(), assertion, null)))
        .andExpect(status().isOk())
        .andReturn();
    Cookie session = findCookie(verifyResult, AuthTestSupport.SESSION_COOKIE);
    assertThat(session).isNotNull();
    MockMvc operatorMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
        .apply(SecurityMockMvcConfigurers.springSecurity())
        .defaultRequest(
            org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/")
                .cookie(session))
        .build();
    long before = auditLogRepository.count();
    MvcResult accepted = operatorMvc
        .perform(post("/api/commands")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                """
                {
                  "siteId": "INDORE",
                  "lineId": "LINE-01",
                  "tagCode": "VALVE_101_POS",
                  "targetValue": 41.0,
                  "requestedBy": "spoofed-other@factory.com",
                  "reason": "console webauthn"
                }
                """))
        .andExpect(status().isAccepted())
        .andReturn();
    String commandId = objectMapper
        .readTree(accepted.getResponse().getContentAsString())
        .get("commandId")
        .asText();
    assertThat(auditLogRepository.findByCommandId(UUID.fromString(commandId)).orElseThrow().getRequestedBy())
        .isEqualTo(OPERATOR_ID);
    assertThat(auditLogRepository.count()).isEqualTo(before + 1);
  }

  private RegistrationPayload enrollFieldWebAuthn() throws Exception {
    MvcResult tokenResult = adminMvc
        .perform(post("/api/logbook/admin/actors/" + OPERATOR_ID + "/field-credentials/enrollment-token"))
        .andExpect(status().isCreated())
        .andReturn();
    String enrollmentToken = objectMapper
        .readTree(tokenResult.getResponse().getContentAsString())
        .get("enrollmentToken")
        .asText();
    MvcResult options = anonymousMvc
        .perform(post("/api/logbook/field/credentials/register/options")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"enrollmentToken\":\"" + enrollmentToken + "\"}"))
        .andExpect(status().isOk())
        .andReturn();
    String challenge =
        objectMapper.readTree(options.getResponse().getContentAsString()).get("challenge").asText();
    RegistrationPayload payload = WebAuthnRegistrationTestSupport.cloneWithChallengeAndRpId(
        challenge, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, WebAuthnRegistrationTestSupport.UvMode.REQUIRED);
    anonymousMvc
        .perform(post("/api/logbook/field/credentials/register/verify")
            .contentType(MediaType.APPLICATION_JSON)
            .content(WebAuthnRegistrationTestSupport.verifyRequestJson(enrollmentToken, "phone", payload)))
        .andExpect(status().isCreated());
    return payload;
  }

  private RegistrationPayload enrollConsoleWebAuthn() throws Exception {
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

  private static Cookie findCookie(MvcResult result, String name) {
    for (Cookie cookie : result.getResponse().getCookies()) {
      if (name.equals(cookie.getName())) {
        return cookie;
      }
    }
    return null;
  }
}