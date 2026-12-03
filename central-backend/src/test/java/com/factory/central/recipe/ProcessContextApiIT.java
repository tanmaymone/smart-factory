package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.TagMappingRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
@Tag("SF-M61")
class ProcessContextApiIT extends RecipeM61TestSupport {

    @Container
    static final PostgreSQLContainer<?> postgres = POSTGRES;

    @Container
    static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LineRepository lineRepository;
    @Autowired private TagMappingRepository tagRepository;

    private MockMvc adminMvc;

    @BeforeEach
    void setUp() throws Exception {
        purgeRecipeData(jdbc);
        activateLine(lineRepository, "INDORE", "LINE-01");
        Cookie admin = AuthTestSupport.adminSession(springMvc);
        adminMvc = mvc(ctx, admin);
    }

    @Test
    void sfM6101ProcessContextUpsertExportAndTagCascade() throws Exception {
        adminMvc.perform(put("/api/recipes/context/lines/INDORE/LINE-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"processType":"API Reactor","unitOperations":"Heat/Cool"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerActorId").value(AuthTestSupport.ADMIN_ID));

        adminMvc.perform(get("/api/recipes/context/lines/INDORE/LINE-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.processType").value("API Reactor"));

        var tag = tagRepository
                .findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "REACTOR_TEMP_C")
                .orElseThrow();
        adminMvc.perform(put("/api/recipes/context/tags/" + tag.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"signalRole":"PV","controlEffects":[],"operatingNotes":"=SUM(A1)"}
                                """))
                .andExpect(status().isOk());

        byte[] csv = adminMvc.perform(get("/api/recipes/context/tags/export")
                        .param("siteId", "INDORE")
                        .param("lineId", "LINE-01")
                        .param("format", "csv"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsByteArray();
        assertThat(new String(csv)).contains("'=SUM(A1)");

        adminMvc.perform(delete("/api/registry/tags/" + tag.getId())).andExpect(status().isNoContent());
        adminMvc.perform(get("/api/recipes/context/tags/" + tag.getId())).andExpect(status().isNotFound());
        Integer semanticsCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tag_process_semantics WHERE tag_id = ?", Integer.class, tag.getId());
        assertThat(semanticsCount).isZero();
    }
}