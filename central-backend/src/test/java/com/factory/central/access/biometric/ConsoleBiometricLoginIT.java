package com.factory.central.access.biometric;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.AssertionPayload;
import com.factory.central.access.biometric.webauthn.WebAuthnAssertionTestSupport.UvMode;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport;
import com.factory.central.access.biometric.webauthn.WebAuthnRegistrationTestSupport.RegistrationPayload;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
@Tag("TC1")
class ConsoleBiometricLoginIT {

    private static final String OPERATOR_ID = "operator-console-bio@factory.com";
    private static final String OPERATOR_PASSWORD = "operator-console-bio";
    private static final String WEBAUTHN_ORIGIN = "https://sf.local";
    private static final String WEBAUTHN_RP_ID = "sf.local";

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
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
                    "Console Bio Operator",
                    com.factory.central.access.ActorRole.OPERATOR,
                    OPERATOR_PASSWORD);
        }
    }

    @Test
    void operatorWebAuthnEnrollAndConsoleLogin() throws Exception {
        RegistrationPayload credential = enrollOperatorConsole();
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

        MvcResult challengeResult = anonymousMvc
                .perform(post("/api/auth/webauthn/challenge")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actorId\":\"" + OPERATOR_ID + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode challengeBody = objectMapper.readTree(challengeResult.getResponse().getContentAsString());
        String challengeId = challengeBody.get("challengeId").asText();
        String challenge = challengeBody.get("challenge").asText();
        AssertionPayload assertion = WebAuthnAssertionTestSupport.buildGet(
                credential, challenge, WEBAUTHN_ORIGIN, WEBAUTHN_RP_ID, 1, UvMode.REQUIRED, false);
        MvcResult verifyResult = anonymousMvc
                .perform(post("/api/auth/webauthn/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(WebAuthnAssertionTestSupport.verifyRequestJson(challengeId, assertion, null)))
                .andExpect(status().isOk())
                .andReturn();
        Cookie session = null;
        for (Cookie cookie : verifyResult.getResponse().getCookies()) {
            if (AuthTestSupport.SESSION_COOKIE.equals(cookie.getName())) {
                session = cookie;
            }
        }
        assertThat(session).isNotNull();
        Integer webauthnSessions = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auth_sessions WHERE actor_id = ? AND login_method = 'WEBAUTHN' AND revoked_at IS NULL",
                Integer.class,
                OPERATOR_ID);
        assertThat(webauthnSessions).isGreaterThanOrEqualTo(1);
    }

    private RegistrationPayload enrollOperatorConsole() throws Exception {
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
}