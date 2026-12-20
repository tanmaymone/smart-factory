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
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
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
        new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()))
                .executeWithoutResult(status -> {
                    jdbc.queryForObject(
                            "SELECT set_config('smartfactory.recipe_scope_delete', 'on', true)",
                            String.class);
                    jdbc.update(
                            """
                            UPDATE recipe
                               SET live = FALSE, live_version_id = NULL, not_live_reason = NULL
                             WHERE site_id = 'INDORE' AND line_id = 'LINE-01'
                            """);
                    jdbc.update("DELETE FROM recipe_execution_log WHERE site_id = 'INDORE' AND line_id = 'LINE-01'");
                    jdbc.update(
                            """
                            DELETE FROM recipe_version
                             WHERE recipe_id IN (
                               SELECT id FROM recipe WHERE site_id = 'INDORE' AND line_id = 'LINE-01')
                            """);
                    jdbc.update("DELETE FROM recipe WHERE site_id = 'INDORE' AND line_id = 'LINE-01'");
                    jdbc.update("DELETE FROM critical_write_request");
                });
        withTableTriggerDisabled(
                jdbc,
                "command_audit_logs",
                "trg_command_audit_logs_immutable",
                () -> jdbc.update("DELETE FROM command_audit_logs"));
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