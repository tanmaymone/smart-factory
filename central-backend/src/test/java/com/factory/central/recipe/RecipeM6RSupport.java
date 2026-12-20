package com.factory.central.recipe;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

final class RecipeM6RSupport {

    private RecipeM6RSupport() {}

    static final String CONDITION =
            """
            {"type":"PREDICATE","metric":"VALUE","tagCode":"REACTOR_TEMP_C","operator":"GT","threshold":80.0}
            """;

    static final String ACTION =
            """
            {"targetTagCode":"VALVE_101_POS","targetValue":35.0}
            """;

    static JsonNode createRecipe(MockMvc mvc, ObjectMapper mapper, String code) throws Exception {
        MvcResult result = mvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"%s","name":"%s"}
                                """
                                        .formatted(code, code)))
                .andExpect(status().isCreated())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString());
    }

    static String firstVersionId(JsonNode recipe) {
        return recipe.get("versions").get(0).get("id").asText();
    }

    static void saveDraft(MockMvc mvc, String versionId) throws Exception {
        mvc.perform(put("/api/recipes/versions/" + versionId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"condition":%s,"action":%s,"dwellSeconds":0,"cooldownSeconds":0}
                                """
                                        .formatted(CONDITION, ACTION)))
                .andExpect(status().isOk());
    }

    static void approve(MockMvc adminMvc, String versionId) throws Exception {
        adminMvc.perform(post("/api/recipes/versions/" + versionId + "/approve"))
                .andExpect(status().isOk());
    }

    static void setLive(MockMvc mvc, String recipeId, boolean live) throws Exception {
        mvc.perform(put("/api/recipes/" + recipeId + "/live")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"live\":" + live + "}"))
                .andExpect(status().isOk());
    }

    static String ingestBody(String tag, double value, Instant ts) {
        String iso = ts.truncatedTo(ChronoUnit.MILLIS).toString();
        return """
                {"siteId":"INDORE","lineId":"LINE-01","timestamp":"%s","readings":[{"tagCode":"%s","value":%s,"quality":"GOOD","sourceTimestamp":"%s"}]}
                """
                .formatted(iso, tag, value, iso);
    }
}
