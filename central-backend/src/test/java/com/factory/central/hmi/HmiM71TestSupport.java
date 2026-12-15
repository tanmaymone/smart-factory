package com.factory.central.hmi;

import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.recipe.RecipeM61TestSupport;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.RegistryLifecycle;
import jakarta.servlet.http.Cookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

public abstract class HmiM71TestSupport extends RecipeM61TestSupport {

    public static void registerHmiProperties(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
        registry.add("app.hmi.object-storage.endpoint", () -> "http://127.0.0.1:1");
        registry.add("app.hmi.object-storage.bucket", () -> "");
    }

    public static void purgeHmiData(JdbcTemplate jdbc) {
        jdbc.execute("ALTER TABLE hmi_screen_version DISABLE TRIGGER trg_hmi_screen_version_published_immutable");
        try {
            jdbc.update("DELETE FROM hmi_screen_version");
            jdbc.update("DELETE FROM hmi_screen");
        } finally {
            jdbc.execute("ALTER TABLE hmi_screen_version ENABLE TRIGGER trg_hmi_screen_version_published_immutable");
        }
    }

    public static Cookie seedAndLogin(
            MockMvc springMvc,
            WebApplicationContext ctx,
            ActorRepository actors,
            PasswordEncoder encoder,
            String actorId,
            ActorRole role,
            String password)
            throws Exception {
        return RecipeM61TestSupport.seedAndLogin(springMvc, ctx, actors, encoder, actorId, role, password);
    }

    public static void setTagLifecycle(JdbcTemplate jdbc, String siteId, String lineId, String tagCode, RegistryLifecycle lifecycle) {
        jdbc.update(
                "UPDATE tag_mappings SET lifecycle = ? WHERE site_id = ? AND line_id = ? AND tag_code = ?",
                lifecycle.name(),
                siteId,
                lineId,
                tagCode);
    }
}