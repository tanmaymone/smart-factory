package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.recipe.persistence.RecipeJdbcRepository;
import com.factory.central.support.JdbcUrls;
import com.factory.central.support.TimescaleImages;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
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
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M6R")
class RegistryScopeDeleteRecipeIT extends RecipeM61TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(POSTGRES.getJdbcUrl()));
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        TimescaleImages.DOCKER_IMAGE.asCompatibleSubstituteFor("postgres");
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ActorRepository actorRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private RecipeJdbcRepository recipeJdbcRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    private MockMvc adminMvc;
    private MockMvc supervisorMvc;
    private MockMvc admin2Mvc;

    @BeforeEach
    void setUp() throws Exception {
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        supervisorMvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "sup-del@factory.com", ActorRole.SUPERVISOR, "sup-del"));
        admin2Mvc = mvc(ctx, seedAndLogin(springMvc, ctx, actorRepository, passwordEncoder, "adm-del@factory.com", ActorRole.ONBOARDING_ADMIN, "adm-del"));
    }

    @Test
    void draftLineDeleteSucceedsWithApprovedVersionAndExecutionLog() throws Exception {
        seedDraftScope();
        UUID recipeId = seedApprovedRecipeWithLog();
        UUID commandId = UUID.randomUUID();
        jdbc.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, requested_value, requested_by, reason, status, created_at, origin_type)
                VALUES (?, 'SITE-RCP', 'LINE-RCP', 'VALVE_X', '1', 'tester', 'keep', 'ACKED', now(), 'OPERATOR')
                """,
                commandId);
        adminMvc.perform(delete("/api/registry/lines/SITE-RCP/LINE-RCP")).andExpect(status().isNoContent());
        Integer recipes = jdbc.queryForObject("SELECT COUNT(*) FROM recipe WHERE id = ?", Integer.class, recipeId);
        Integer audits = jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs WHERE command_id = ?", Integer.class, commandId);
        assertThat(recipes).isZero();
        assertThat(audits).isEqualTo(1);
        cleanupAudit(commandId);
        cleanupSite();
    }

    @Test
    void auditRowsRemainAfterDelete() throws Exception {
        draftLineDeleteSucceedsWithApprovedVersionAndExecutionLog();
    }

    @Test
    void gucClearedAfterCommit() {
        transactionTemplate.executeWithoutResult(status -> recipeJdbcRepository.enableScopeDelete());
        String setting = jdbc.queryForObject("SELECT current_setting('smartfactory.recipe_scope_delete', true)", String.class);
        assertThat(setting == null || setting.isBlank() || "off".equals(setting)).isTrue();
    }

    @Test
    void gucClearedAfterRollback() {
        transactionTemplate.executeWithoutResult(status -> {
            recipeJdbcRepository.enableScopeDelete();
            status.setRollbackOnly();
        });
        String setting = jdbc.queryForObject("SELECT current_setting('smartfactory.recipe_scope_delete', true)", String.class);
        assertThat(setting == null || setting.isBlank() || "off".equals(setting)).isTrue();
    }

    @Test
    void deletePreviewReturnsRecipeCountWithoutBatchBlockers() throws Exception {
        seedDraftScope();
        seedApprovedRecipeWithLog();
        adminMvc.perform(post("/api/registry/lines/SITE-RCP/LINE-RCP/delete-preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipeCount").value(1))
                .andExpect(jsonPath("$.batchRunCount").doesNotExist())
                .andExpect(jsonPath("$.blockers").isEmpty());
        cleanupSite();
    }

    @Test
    void recipeCountDoesNotBlockDelete() throws Exception {
        seedDraftScope();
        seedApprovedRecipeWithLog();
        adminMvc.perform(delete("/api/registry/lines/SITE-RCP/LINE-RCP")).andExpect(status().isNoContent());
        cleanupSite();
    }

    @Test
    void purgeClearsLivePointerBeforeLineDelete() throws Exception {
        seedDraftScope();
        UUID recipeId = seedApprovedRecipeWithLog();
        jdbc.update("UPDATE recipe SET live = TRUE, live_version_id = (SELECT id FROM recipe_version WHERE recipe_id = ?) WHERE id = ?", recipeId, recipeId);
        adminMvc.perform(delete("/api/registry/lines/SITE-RCP/LINE-RCP")).andExpect(status().isNoContent());
        Integer lines = jdbc.queryForObject(
                "SELECT COUNT(*) FROM lines WHERE site_id = 'SITE-RCP' AND id = 'LINE-RCP'", Integer.class);
        assertThat(lines).isZero();
        cleanupSite();
    }

    private void seedDraftScope() throws Exception {
        cleanupSite();
        adminMvc.perform(post("/api/registry/sites")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteCode\":\"SITE-RCP\",\"name\":\"Recipe Del\",\"timezone\":\"UTC\",\"lifecycle\":\"DRAFT\"}"))
                .andExpect(status().isCreated());
        adminMvc.perform(post("/api/registry/lines")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteCode\":\"SITE-RCP\",\"lineCode\":\"LINE-RCP\",\"name\":\"L\",\"lifecycle\":\"DRAFT\"}"))
                .andExpect(status().isCreated());
        adminMvc.perform(post("/api/registry/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"SITE-RCP","lineId":"LINE-RCP","tagCode":"TEMP_X","description":"t","protocol":"OPC_UA",
                                 "endpointUrl":"opc.tcp://localhost","externalAddress":"nsu=http://example;i=9","dataType":"FLOAT",
                                 "unit":"C","writable":false,"deadband":0.1,"lifecycle":"ACTIVE"}
                                """))
                .andExpect(status().isCreated());
        adminMvc.perform(post("/api/registry/tags")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"SITE-RCP","lineId":"LINE-RCP","tagCode":"VALVE_X","description":"v","protocol":"OPC_UA",
                                 "endpointUrl":"opc.tcp://localhost","externalAddress":"nsu=http://example;i=10","dataType":"FLOAT",
                                 "unit":"%","writable":true,"minValue":0,"maxValue":100,"deadband":0.1,"lifecycle":"ACTIVE"}
                                """))
                .andExpect(status().isCreated());
        jdbc.update("UPDATE lines SET lifecycle = 'ACTIVE' WHERE site_id = 'SITE-RCP' AND id = 'LINE-RCP'");
        jdbc.update("UPDATE sites SET lifecycle = 'ACTIVE' WHERE id = 'SITE-RCP'");
    }

    private UUID seedApprovedRecipeWithLog() throws Exception {
        var created = supervisorMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteId\":\"SITE-RCP\",\"lineId\":\"LINE-RCP\",\"code\":\"DEL-RCP\",\"name\":\"Del\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode recipe = objectMapper.readTree(created.getResponse().getContentAsString());
        String recipeId = recipe.get("id").asText();
        String versionId = recipe.get("versions").get(0).get("id").asText();
        supervisorMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":{"type":"PREDICATE","metric":"VALUE","tagCode":"TEMP_X","operator":"GT","threshold":1},
                                 "action":{"targetTagCode":"VALVE_X","targetValue":10.0}}
                                """))
                .andExpect(status().isOk());
        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isOk());
        jdbc.update("UPDATE lines SET lifecycle = 'DRAFT' WHERE site_id = 'SITE-RCP' AND id = 'LINE-RCP'");
        jdbc.update("UPDATE sites SET lifecycle = 'DRAFT' WHERE id = 'SITE-RCP'");
        jdbc.update(
                """
                INSERT INTO recipe_execution_log (
                    id, recipe_id, recipe_version_id, live_epoch, site_id, line_id, triggered_at, input_vector_jsonb, outcome)
                VALUES (?, ?::uuid, ?::uuid, 1, 'SITE-RCP', 'LINE-RCP', now(), '{}'::jsonb, 'SKIPPED_COOLDOWN')
                """,
                UUID.randomUUID(),
                recipeId,
                versionId);
        return UUID.fromString(recipeId);
    }

    private void cleanupSite() throws Exception {
        jdbc.update("UPDATE recipe SET live = FALSE, live_version_id = NULL WHERE site_id = 'SITE-RCP'");
        adminMvc.perform(delete("/api/registry/sites/SITE-RCP"));
        jdbc.update("DELETE FROM tag_mappings WHERE site_id = 'SITE-RCP'");
        jdbc.update("DELETE FROM lines WHERE site_id = 'SITE-RCP'");
        jdbc.update("DELETE FROM sites WHERE id = 'SITE-RCP'");
    }

    private void cleanupAudit(UUID commandId) {
        jdbc.execute("ALTER TABLE command_audit_logs DISABLE TRIGGER trg_command_audit_logs_immutable");
        try {
            jdbc.update("DELETE FROM command_audit_logs WHERE command_id = ?", commandId);
        } finally {
            jdbc.execute("ALTER TABLE command_audit_logs ENABLE TRIGGER trg_command_audit_logs_immutable");
        }
    }
}
