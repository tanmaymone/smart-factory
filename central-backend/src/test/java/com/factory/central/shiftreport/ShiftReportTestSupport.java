package com.factory.central.shiftreport;

import com.factory.central.support.JdbcUrls;

import com.factory.central.support.TimescaleImages;

import com.factory.central.access.AuthTestSupport;
import com.factory.central.cache.EdgeHealthCache;
import com.factory.central.cache.EdgeHealthState;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.icegreen.greenmail.configuration.GreenMailConfiguration;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public abstract class ShiftReportTestSupport {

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

    public static final AtomicReference<Supplier<String>> LLM_RESPONSE = new AtomicReference<>(ShiftReportTestSupport::validLlmJson);
    private static com.sun.net.httpserver.HttpServer LLM_SERVER;
    private static int llmPort;

    public static GreenMailExtension greenMail() {
        return new GreenMailExtension(ServerSetupTest.SMTP)
                .withConfiguration(GreenMailConfiguration.aConfig().withUser("shift@test.local", "shift@test.local"));
    }

    public static void startLlmStub() throws IOException {
        if (LLM_SERVER != null) {
            return;
        }
        LLM_SERVER = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress(0), 0);
        llmPort = LLM_SERVER.getAddress().getPort();
        LLM_SERVER.createContext("/v1/chat/completions", exchange -> {
            byte[] body = LLM_RESPONSE.get().get().getBytes(StandardCharsets.UTF_8);
            String openAi =
                    "{\"choices\":[{\"message\":{\"content\":" + new ObjectMapper().writeValueAsString(body) + "}}]}";
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, openAi.getBytes(StandardCharsets.UTF_8).length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(openAi.getBytes(StandardCharsets.UTF_8));
            }
        });
        LLM_SERVER.start();
    }

    public static void registerBase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> JdbcUrls.forTestDataSource(POSTGRES.getJdbcUrl()));
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add(
                "app.mqtt.broker-url",
                () -> "tcp://" + MOSQUITTO.getHost() + ":" + MOSQUITTO.getMappedPort(1883));
        AuthTestSupport.registerBootstrapAdmin(registry);
        registry.add("app.scheduling.enabled", () -> "false");
        registry.add("app.shiftreport.enabled", () -> "true");
        registry.add("app.shiftreport.llm.enabled", () -> "true");
        registry.add("app.shiftreport.llm.model-id", () -> "test-model");
        try {
            startLlmStub();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
        registry.add("app.shiftreport.llm.base-url", () -> "http://127.0.0.1:" + llmPort + "/v1");
        registry.add("app.shiftreport.mail.from", () -> "noreply@factory.local");
        registry.add("app.shiftreport.mail.host", () -> "127.0.0.1");
        registry.add("app.shiftreport.mail.port", () -> String.valueOf(ServerSetupTest.SMTP.getPort()));
        registry.add("app.shiftreport.mail.starttls-enabled", () -> "false");
        registry.add("app.shiftreport.mail.username", () -> "");
        registry.add("app.shiftreport.mail.password", () -> "");
    }

    public static MockMvc adminMvc(MockMvc springMvc, WebApplicationContext ctx) throws Exception {
        Cookie admin = AuthTestSupport.adminSession(springMvc);
        return AuthTestSupport.secureMvc(ctx, admin);
    }

    public static void seedOnline(EdgeHealthCache cache, String siteId) {
        Instant now = Instant.now();
        cache.put(new EdgeHealthState(siteId, now, now, true, "UP", 1L, "OPC_UA", "opc://test", 0));
    }

    public static void activateLine(LineRepository lines, String siteId, String lineId) {
        lines.findById(new com.factory.central.registry.LineId(siteId, lineId)).ifPresent(line -> {
            line.apply(line.getName(), RegistryLifecycle.ACTIVE);
            lines.save(line);
        });
    }

    public static String validLlmJson() {
        return """
                {
                  "executiveSummary":"Shift completed within expected bounds.",
                  "highlights":["Telemetry stable"],
                  "anomalies":[],
                  "handoffWatchItems":["Monitor valve"],
                  "disclaimer":"Advisory only.",
                  "confidence":0.8
                }
                """;
    }

    public static WindowBounds yesterdayShiftUtc() {
        LocalDate day = LocalDate.now(ZoneId.of("UTC")).minusDays(1);
        Instant start = day.atTime(LocalTime.of(6, 0)).atZone(ZoneId.of("UTC")).toInstant();
        Instant end = day.atTime(LocalTime.of(14, 0)).atZone(ZoneId.of("UTC")).toInstant();
        return new WindowBounds(start, end);
    }

    public record WindowBounds(Instant start, Instant end) {}

    public static String createSchedule(MockMvc adminMvc, ObjectMapper mapper, String siteId, String lineId)
            throws Exception {
        var result = adminMvc.perform(
                        post("/api/shift-reports/schedules")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {
                                          "siteId":"%s",
                                          "lineId":"%s",
                                          "name":"Night",
                                          "localStart":"00:00:00",
                                          "localEnd":"23:59:00",
                                          "weekdayMask":127,
                                          "enabled":true
                                        }
                                        """
                                                .formatted(siteId, lineId)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode root = mapper.readTree(result.getResponse().getContentAsString());
        return root.get("id").asText();
    }

    public static void addRecipient(MockMvc adminMvc, String scheduleId, String email) throws Exception {
        adminMvc.perform(
                        post("/api/shift-reports/schedules/" + scheduleId + "/recipients")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(
                                        """
                                        {"email":"%s","enabled":true}
                                        """
                                                .formatted(email)))
                .andExpect(status().isCreated());
    }

    public static String triggerBody(WindowBounds w) {
        return """
                {"shiftWindowStart":"%s","shiftWindowEnd":"%s"}
                """
                .formatted(w.start().toString(), w.end().toString());
    }
}