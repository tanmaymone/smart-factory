package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.registry.LineRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M69")
class RecipeQuickRuleIT extends RecipeM63TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired MockMvc springMvc;
    @Autowired WebApplicationContext ctx;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper objectMapper;
    @Autowired EdgeHealthCache edgeHealthCache;
    @Autowired LineRepository lineRepository;
    @Autowired ActorRepository actorRepository;
    @Autowired PasswordEncoder passwordEncoder;

    MockMvc adminMvc;
    MockMvc admin2Mvc;
    MockMvc operatorMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        seedOnlineEdge(edgeHealthCache, "INDORE");
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        admin2Mvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "admin2-m69quick@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m69quick"));
        operatorMvc = mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actorRepository,
                        passwordEncoder,
                        "operator-m69quick@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m69quick"));
    }

    @Test
    void sfM69QuickRuleDraftOwnershipAndAst() throws Exception {
        String body = quickRuleBody("PROPOSE_COMMAND", "ABOVE", 80, 0, null, null);
        String created =
                adminMvc.perform(post("/api/recipes/quick-rules").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.versionStatus").value("DRAFT"))
                        .andReturn()
                        .getResponse()
                        .getContentAsString();
        String versionId = objectMapper.readTree(created).get("recipeVersionId").asText();

        adminMvc.perform(post("/api/recipes/quick-rules").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipeVersionId").value(versionId));

        admin2Mvc.perform(post("/api/recipes/quick-rules").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUICK_RULE_DRAFT_PENDING"));

        adminMvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isForbidden());

        String falling = quickRuleBody("SHADOW", "FALLING_FASTER_THAN", 2, 0, null, null);
        adminMvc.perform(post("/api/recipes/quick-rules").contentType(MediaType.APPLICATION_JSON).content(falling))
                .andExpect(status().isOk());
        String conditionJson = jdbc.queryForObject(
                "SELECT condition_jsonb::text FROM recipe_rule ORDER BY id DESC LIMIT 1", String.class);
        assertThat(conditionJson).contains("\"operator\": \"LT\"").contains("-0.0333333");

        operatorMvc.perform(post("/api/recipes/quick-rules").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());

        adminMvc.perform(post("/api/recipes/quick-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(quickRuleBody("AUTO_COMMAND", "ABOVE", 80, 0, null, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("AUTO_MODE_REQUIRES_PROMOTION"));

        adminMvc.perform(post("/api/recipes/quick-rules")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(quickRuleBody("SHADOW", "RISING_FASTER_THAN", 0, 0, null, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INVALID_RULE_AST"));
    }

  private String quickRuleBody(
            String mode,
            String comparator,
            double threshold,
            int dwell,
            String accelComparator,
            Double accel) {
        String safety =
                accel == null
                        ? "{\"cooldownSeconds\":60}"
                        : "{\"cooldownSeconds\":60,\"accelerationComparator\":\"%s\",\"accelerationPerSecond2\":%s}"
                                .formatted(accelComparator, accel);
        return """
                {
                  "siteId":"INDORE","lineId":"LINE-01",
                  "sensorTagCode":"REACTOR_TEMP_C",
                  "condition":{"comparator":"%s","threshold":%s,"dwellSeconds":%d},
                  "targetTagCode":"REACTOR_TEMP_SP","targetValue":45.0,
                  "startingMode":"%s","safety":%s
                }
                """
                .formatted(comparator, threshold, dwell, mode, safety);
    }
}