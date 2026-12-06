package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.AuthTestSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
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
@Tag("SF-M68")
class RecipeDemoSeedDisabledIT extends RecipeM61TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("app.recipe.demo-seed-enabled", () -> "false");
    }

    @Autowired private MockMvc springMvc;
    @Autowired private WebApplicationContext ctx;

    @Test
    void sfM6801DemoSeedDisabledByDefault() throws Exception {
        var adminMvc = mvc(ctx, AuthTestSupport.adminSession(springMvc));
        adminMvc.perform(get("/api/recipes/demo/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false));
        adminMvc.perform(post("/api/recipes/demo/seed")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"siteId\":\"INDORE\",\"lineId\":\"LINE-01\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("RECIPE_DEMO_SEED_DISABLED"));
    }
}