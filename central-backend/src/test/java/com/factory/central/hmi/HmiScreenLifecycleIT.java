package com.factory.central.hmi;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@Tag("SF-M71")
class HmiScreenLifecycleIT extends HmiM71TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerHmiProperties(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private ObjectMapper objectMapper;

    private MockMvc adminMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeHmiData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        setTagLifecycle(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", RegistryLifecycle.ACTIVE);
        adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
    }

    @Test
    @Tag("SF-M71-01")
    void lifecyclePublishPromotionAndDefault() throws Exception {
        MvcResult screen = adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"MAIN","name":"Main","isDefault":true}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String screenId = objectMapper.readTree(screen.getResponse().getContentAsString()).get("id").asText();

        String draftBody =
                """
                {
                  "canvasWidth": 800,
                  "canvasHeight": 600,
                  "elements": [
                    {
                      "type": "IO_FIELD",
                      "id": "t1",
                      "x": 10, "y": 10, "width": 120, "height": 40, "z": 1,
                      "click": {"type": "NONE"},
                      "rules": [
                        {"op": "GT", "tagCode": "REACTOR_TEMP_C", "value": 50.0,
                         "effect": {"kind": "FILL_COLOR", "color": "#FF0000"}}
                      ],
                      "tagCode": "REACTOR_TEMP_C",
                      "fractionDigits": 1,
                      "showUnit": true
                    }
                  ]
                }
                """;
        MvcResult v1 = adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(draftBody))
                .andExpect(status().isCreated())
                .andReturn();
        String versionId = objectMapper.readTree(v1.getResponse().getContentAsString()).get("id").asText();

        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configHash").isNotEmpty())
                .andExpect(jsonPath("$.status").value("PUBLISHED"));

        adminMvc.perform(get("/api/hmi/runtime?siteId=INDORE&lineId=LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version.configHash").value(org.hamcrest.Matchers.hasLength(64)))
                .andExpect(jsonPath("$.version.referencedTagCodes[0]").value("REACTOR_TEMP_C"));

        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions"))
                .andExpect(status().isCreated());

        String v2Id = jdbc.queryForObject(
                "SELECT id FROM hmi_screen_version WHERE screen_id = ?::uuid AND version_number = 2",
                String.class,
                screenId);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + v2Id + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk());

        Integer published = jdbc.queryForObject(
                "SELECT COUNT(*) FROM hmi_screen_version WHERE screen_id = ?::uuid AND status = 'PUBLISHED'",
                Integer.class,
                screenId);
        org.assertj.core.api.Assertions.assertThat(published).isEqualTo(1);

        adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"ALT","name":"Alt","isDefault":true}
                                """))
                .andExpect(status().isCreated());

        Boolean mainDefault = jdbc.queryForObject(
                "SELECT is_default FROM hmi_screen WHERE screen_code = 'MAIN'", Boolean.class);
        org.assertj.core.api.Assertions.assertThat(mainDefault).isFalse();
    }

    @Test
    @Tag("SF-M71-02")
    void validationAndPublishGates() throws Exception {
        long auditBefore = jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs", Long.class);
        MvcResult screen = adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"VAL","name":"Val","isDefault":false}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String screenId = objectMapper.readTree(screen.getResponse().getContentAsString()).get("id").asText();
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"canvasWidth":800,"canvasHeight":600,"elements":[{"type":"BOGUS","id":"x","x":0,"y":0,"width":10,"height":10,"z":0,"click":{"type":"NONE"},"rules":[]}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HMI_UNKNOWN_WIDGET"));

        MvcResult draft = adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validDraft("REACTOR_TEMP_C", "NONE", null)))
                .andExpect(status().isCreated())
                .andReturn();
        String versionId = objectMapper.readTree(draft.getResponse().getContentAsString()).get("id").asText();

        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HMI_VALIDATION_FAILED"));

        setTagLifecycle(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", RegistryLifecycle.DRAFT);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("HMI_TAG_NOT_ACTIVE"));

        setTagLifecycle(jdbc, "INDORE", "LINE-01", "REACTOR_TEMP_C", RegistryLifecycle.ACTIVE);

        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedRevision":1,"canvasWidth":800,"canvasHeight":600,"elements":[{
                                  "type":"IO_FIELD","id":"a","x":0,"y":0,"width":80,"height":30,"z":0,
                                  "click":{"type":"FAKE"},"rules":[],"tagCode":"REACTOR_TEMP_C","fractionDigits":0,"showUnit":false
                                }]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HMI_AST_INVALID"));

        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedRevision":1,"canvasWidth":800,"canvasHeight":600,"elements":[{
                                  "type":"IO_FIELD","id":"a","x":0,"y":0,"width":80,"height":30,"z":0,
                                  "click":{"type":"NONE"},"rules":[{"op":"GT","tagCode":"REACTOR_TEMP_C",
                                    "effect":{"kind":"VISIBLE","visible":true}}],
                                  "tagCode":"REACTOR_TEMP_C","fractionDigits":0,"showUnit":false
                                }]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HMI_AST_INVALID"));

        int rev = currentRevision(versionId);
        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withRevision(rev, validDraft("REACTOR_TEMP_C", "OPEN_WRITE_MODAL", "REACTOR_TEMP_C"))))
                .andExpect(status().isOk());

        rev = currentRevision(versionId);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":" + rev + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("HMI_TAG_NOT_WRITABLE"));

        rev = currentRevision(versionId);
        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withRevision(rev, writeFieldDraft("REACTOR_TEMP_C"))))
                .andExpect(status().isOk());

        rev = currentRevision(versionId);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":" + rev + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("HMI_TAG_NOT_WRITABLE"));

        rev = currentRevision(versionId);
        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withRevision(rev, validDraft("NO_SUCH_TAG", "NONE", null))))
                .andExpect(status().isOk());

        rev = currentRevision(versionId);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":" + rev + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("HMI_TAG_NOT_FOUND"));

        rev = currentRevision(versionId);
        StringBuilder many = new StringBuilder(
                "{\"expectedRevision\":" + rev + ",\"canvasWidth\":800,\"canvasHeight\":600,\"elements\":[");
        for (int i = 0; i < 201; i++) {
            if (i > 0) {
                many.append(',');
            }
            many.append(
                    """
                    {"type":"STATIC_TEXT_BOX","id":"e%d","x":0,"y":0,"width":10,"height":10,"z":0,
                     "click":{"type":"NONE"},"rules":[],"text":"t"}
                    """
                            .formatted(i));
        }
        many.append("]}");
        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(many.toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HMI_ELEMENT_CAP"));

        lineRepository
                .findById(new com.factory.central.registry.LineId("INDORE", "LINE-01"))
                .ifPresent(line -> {
                    line.apply(line.getName(), RegistryLifecycle.DRAFT);
                    lineRepository.save(line);
                });
        rev = currentRevision(versionId);
        adminMvc.perform(put("/api/hmi/screens/" + screenId + "/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"expectedRevision":%d,"canvasWidth":800,"canvasHeight":600,"elements":[
                                  {"type":"STATIC_TEXT_BOX","id":"s","x":0,"y":0,"width":80,"height":20,"z":0,
                                   "click":{"type":"NONE"},"rules":[],"text":"Hi"}]}
                                """
                                        .formatted(rev)))
                .andExpect(status().isOk());
        rev = currentRevision(versionId);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":" + rev + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("HMI_TAG_NOT_ACTIVE"));

        org.assertj.core.api.Assertions.assertThat(
                        jdbc.queryForObject("SELECT COUNT(*) FROM command_audit_logs", Long.class))
                .isEqualTo(auditBefore);
    }

    @Test
    @Tag("SF-M71-09")
    void archivedVersionForkAndDelete() throws Exception {
        MvcResult screen = adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"ARC","name":"Arc","isDefault":false}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String screenId = objectMapper.readTree(screen.getResponse().getContentAsString()).get("id").asText();

        MvcResult v1 = adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validDraft("REACTOR_TEMP_C", "NONE", null)))
                .andExpect(status().isCreated())
                .andReturn();
        String v1Id = objectMapper.readTree(v1.getResponse().getContentAsString()).get("id").asText();
        jdbc.update(
                """
                UPDATE hmi_screen_version
                   SET background_object_key = 'hmi/shared-bg', background_content_type = 'image/png'
                 WHERE id = ?::uuid
                """,
                v1Id);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + v1Id + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk());

        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")).andExpect(status().isCreated());

        String v2Id = jdbc.queryForObject(
                "SELECT id::text FROM hmi_screen_version WHERE screen_id = ?::uuid AND version_number = 2",
                String.class,
                screenId);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + v2Id + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk());

        String archivedId = jdbc.queryForObject(
                "SELECT id::text FROM hmi_screen_version WHERE screen_id = ?::uuid AND version_number = 1",
                String.class,
                screenId);
        String publishedId = jdbc.queryForObject(
                "SELECT id::text FROM hmi_screen_version WHERE screen_id = ?::uuid AND status = 'PUBLISHED'",
                String.class,
                screenId);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                        "SELECT status FROM hmi_screen_version WHERE id = ?::uuid", String.class, archivedId))
                .isEqualTo("ARCHIVED");

        adminMvc.perform(delete("/api/hmi/screens/" + screenId + "/versions/" + publishedId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HMI_VERSION_IMMUTABLE"));

        MvcResult forked = adminMvc.perform(
                        post("/api/hmi/screens/" + screenId + "/versions/" + archivedId + "/fork"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn();
        String forkedId = objectMapper.readTree(forked.getResponse().getContentAsString()).get("id").asText();

        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + archivedId + "/fork"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HMI_DRAFT_EXISTS"));

        adminMvc.perform(delete("/api/hmi/screens/" + screenId + "/versions/" + forkedId))
                .andExpect(status().isNoContent());

        adminMvc.perform(delete("/api/hmi/screens/" + screenId + "/versions/" + archivedId))
                .andExpect(status().isNoContent());

        Integer bgRefs = jdbc.queryForObject(
                """
                SELECT COUNT(*) FROM hmi_screen_version
                 WHERE screen_id = ?::uuid AND background_object_key = 'hmi/shared-bg'
                """,
                Integer.class,
                screenId);
        org.assertj.core.api.Assertions.assertThat(bgRefs).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM hmi_screen_version WHERE screen_id = ?::uuid AND status = 'ARCHIVED'",
                        Integer.class,
                        screenId))
                .isZero();
    }

    @Test
    @Tag("SF-M71-09")
    void republishArchivedDoesNotRetainSourceArchivedRow() throws Exception {
        MvcResult screen = adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"REP","name":"Rep","isDefault":false}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String screenId = objectMapper.readTree(screen.getResponse().getContentAsString()).get("id").asText();

        MvcResult v1 = adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validDraft("REACTOR_TEMP_C", "NONE", null)))
                .andExpect(status().isCreated())
                .andReturn();
        String v1Id = objectMapper.readTree(v1.getResponse().getContentAsString()).get("id").asText();
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + v1Id + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk());

        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")).andExpect(status().isCreated());

        String v2Id = jdbc.queryForObject(
                "SELECT id::text FROM hmi_screen_version WHERE screen_id = ?::uuid AND version_number = 2",
                String.class,
                screenId);
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + v2Id + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk());

        String archivedV1Id = jdbc.queryForObject(
                "SELECT id::text FROM hmi_screen_version WHERE screen_id = ?::uuid AND version_number = 1",
                String.class,
                screenId);
        Integer archivedBefore = jdbc.queryForObject(
                "SELECT COUNT(*) FROM hmi_screen_version WHERE screen_id = ?::uuid AND status = 'ARCHIVED'",
                Integer.class,
                screenId);
        org.assertj.core.api.Assertions.assertThat(archivedBefore).isEqualTo(1);

        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + archivedV1Id + "/republish"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.versionNumber").value(3));

        Integer archivedAfter = jdbc.queryForObject(
                "SELECT COUNT(*) FROM hmi_screen_version WHERE screen_id = ?::uuid AND status = 'ARCHIVED'",
                Integer.class,
                screenId);
        org.assertj.core.api.Assertions.assertThat(archivedAfter).isEqualTo(1);

        Integer stillExists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM hmi_screen_version WHERE id = ?::uuid", Integer.class, archivedV1Id);
        org.assertj.core.api.Assertions.assertThat(stillExists).isZero();
    }

    @Test
    @Tag("SF-M71-08")
    void deleteRemovesPublishedScreen() throws Exception {
        MvcResult screen = adminMvc.perform(post("/api/hmi/screens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","screenCode":"OLD","name":"Old","isDefault":false}
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String screenId = objectMapper.readTree(screen.getResponse().getContentAsString()).get("id").asText();
        MvcResult draft = adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validDraft("REACTOR_TEMP_C", "NONE", null)))
                .andExpect(status().isCreated())
                .andReturn();
        String versionId = objectMapper.readTree(draft.getResponse().getContentAsString()).get("id").asText();
        adminMvc.perform(post("/api/hmi/screens/" + screenId + "/versions/" + versionId + "/publish")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectedRevision\":1}"))
                .andExpect(status().isOk());

        adminMvc.perform(delete("/api/hmi/screens/" + screenId)).andExpect(status().isNoContent());

        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM hmi_screen WHERE id = ?::uuid", Integer.class, screenId))
                .isZero();
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                        "SELECT COUNT(*) FROM hmi_screen_version WHERE screen_id = ?::uuid", Integer.class, screenId))
                .isZero();
    }

    private int currentRevision(String versionId) {
        return jdbc.queryForObject(
                "SELECT revision FROM hmi_screen_version WHERE id = ?::uuid", Integer.class, versionId);
    }

    private static String withRevision(int revision, String draftJson) {
        return draftJson.replaceFirst("\\{", "{\"expectedRevision\":" + revision + ",");
    }

    private static String writeFieldDraft(String tagCode) {
        return """
                {"canvasWidth":800,"canvasHeight":600,"elements":[{
                  "type":"WRITE_FIELD","id":"wf","x":0,"y":0,"width":80,"height":30,"z":0,
                  "click":{"type":"NONE"},"rules":[],"tagCode":"%s","fractionDigits":0,"showUnit":false
                }]}
                """
                .formatted(tagCode);
    }

    private static String validDraft(String tagCode, String clickType, String writeTag) {
        String click =
                switch (clickType) {
                    case "OPEN_WRITE_MODAL" ->
                            "{\"type\":\"OPEN_WRITE_MODAL\",\"tagCode\":\"" + writeTag + "\"}";
                    default -> "{\"type\":\"NONE\"}";
                };
        return """
                {"canvasWidth":800,"canvasHeight":600,"elements":[{
                  "type":"IO_FIELD","id":"a","x":0,"y":0,"width":80,"height":30,"z":0,
                  "click":%s,"rules":[],"tagCode":"%s","fractionDigits":0,"showUnit":false
                }]}
                """
                .formatted(click, tagCode);
    }
}