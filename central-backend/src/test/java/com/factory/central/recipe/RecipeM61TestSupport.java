package com.factory.central.recipe;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.registry.TagMappingRepository;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

public abstract class RecipeM61TestSupport {

    public static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
                    TimescaleImages.DOCKER_IMAGE
                            .asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("smart_factory")
            .withUsername("smartfactory")
            .withPassword("smartfactory");

    public static final GenericContainer<?> MOSQUITTO = new GenericContainer<>(DockerImageName.parse("eclipse-mosquitto:2"))
            .withExposedPorts(1883)
            .withCopyFileToContainer(
                    MountableFile.forClasspathResource("mosquitto-test.conf"),
                    "/mosquitto/config/mosquitto.conf");

    public static void registerBaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(POSTGRES.getJdbcUrl()));
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + MOSQUITTO.getHost() + ":" + MOSQUITTO.getMappedPort(1883));
        AuthTestSupport.registerBootstrapAdmin(registry);
    }

    public static void purgeRecipeData(JdbcTemplate jdbc) {
        jdbc.update(
                """
                UPDATE batch_run
                   SET status = 'COMPLETED', ended_at = COALESCE(ended_at, now())
                 WHERE site_id = 'INDORE' AND line_id = 'LINE-01'
                   AND status IN ('RUNNING', 'PAUSED')
                """);
        withTableTriggerDisabled(
                jdbc,
                "batch_phase_history",
                "trg_batch_phase_history_append_only",
                () -> jdbc.update("DELETE FROM batch_phase_history"));
        jdbc.update("DELETE FROM batch_signal_metrics");
        withTableTriggerDisabled(
                jdbc,
                "recipe_rule_execution_log",
                "trg_recipe_rule_execution_log_append_only",
                () -> jdbc.update("DELETE FROM recipe_rule_execution_log"));
        jdbc.update("DELETE FROM recipe_command_proposal");
        jdbc.update("DELETE FROM critical_write_request");
        withTableTriggerDisabled(
                jdbc,
                "command_audit_logs",
                "trg_command_audit_logs_immutable",
                () -> jdbc.update("DELETE FROM command_audit_logs"));
        withTableTriggerDisabled(
                jdbc,
                "recipe_rule",
                "trg_recipe_rule_immutable_when_non_draft",
                () -> jdbc.update("DELETE FROM recipe_rule"));
        jdbc.update("DELETE FROM line_automation_policy");
        jdbc.update("DELETE FROM golden_batch_profile");
        jdbc.update("DELETE FROM batch_phase_summary");
        jdbc.update("DELETE FROM ai_batch_suggestion");
        jdbc.update("DELETE FROM batch_signal_metrics");
        jdbc.update("DELETE FROM batch_run");
        withTableTriggerDisabled(
                jdbc,
                "recipe_phase",
                "trg_recipe_phase_immutable_when_non_draft",
                () -> jdbc.update("DELETE FROM recipe_version"));
        jdbc.update("DELETE FROM recipe");
        jdbc.update("DELETE FROM tag_process_semantics");
        jdbc.update("DELETE FROM line_process_profile");
    }

    /** Re-enables triggers in {@code finally}; DDL disable is table-level, not session-scoped. */
    private static void withTableTriggerDisabled(
            JdbcTemplate jdbc, String table, String trigger, Runnable purgeAction) {
        jdbc.execute("ALTER TABLE " + table + " DISABLE TRIGGER " + trigger);
        try {
            purgeAction.run();
        } finally {
            jdbc.execute("ALTER TABLE " + table + " ENABLE TRIGGER " + trigger);
        }
    }

    public static void activateLine(LineRepository lineRepository, String siteId, String lineId) {
        lineRepository
                .findById(new LineId(siteId, lineId))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.ACTIVE);
                    lineRepository.save(line);
                });
    }

    public static Cookie seedAndLogin(
            MockMvc springMvc,
            WebApplicationContext ctx,
            ActorRepository actors,
            PasswordEncoder encoder,
            String actorId,
            ActorRole role,
            String password) throws Exception {
        AuthTestSupport.seedActor(actors, encoder, actorId, role.name(), role, password);
        return AuthTestSupport.login(springMvc, actorId, password);
    }

    public static MockMvc mvc(WebApplicationContext ctx, Cookie session) {
        return AuthTestSupport.secureMvc(ctx, session);
    }

    public static void seedOnlineEdge(EdgeHealthCache edgeHealthCache, String siteId) {
        Instant now = Instant.now();
        edgeHealthCache.put(new EdgeHealthState(siteId, now, now, true, "UP", 1L, "OPC_UA", "opc://test", 0));
    }
}