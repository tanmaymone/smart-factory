package com.factory.central.batchai;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.batchai.llm.BatchSuggestionModelClient;
import com.factory.central.batchai.llm.BatchSuggestionModelClient.ProposedAction;
import com.factory.central.batchai.llm.ModelClientException;
import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.LatestTagCache;
import com.factory.central.cache.LatestTagState;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

public abstract class BatchAiM65TestSupport extends BatchAiM64TestSupport {

    public static final AtomicReference<Supplier<BatchSuggestionModelClient.ModelSuggestionOutput>> LLM_STUB =
            new AtomicReference<>(BatchAiM65TestSupport::defaultValidLlmOutput);
    public static final java.util.concurrent.atomic.AtomicInteger LLM_INVOCATIONS = new java.util.concurrent.atomic.AtomicInteger();

    public static void registerBatchAiEnabled(DynamicPropertyRegistry registry) {
        registry.add("app.batchai.enabled", () -> "true");
    }

    public static org.springframework.test.web.servlet.MockMvc recipeAdminMvc(
            org.springframework.test.web.servlet.MockMvc springMvc,
            org.springframework.web.context.WebApplicationContext ctx)
            throws Exception {
        return mvc(ctx, AuthTestSupport.adminSession(springMvc));
    }

    public static org.springframework.test.web.servlet.MockMvc recipeApproverMvc(
            org.springframework.test.web.servlet.MockMvc springMvc,
            org.springframework.web.context.WebApplicationContext ctx,
            com.factory.central.access.ActorRepository actors,
            org.springframework.security.crypto.password.PasswordEncoder encoder,
            String loginSuffix)
            throws Exception {
        return mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actors,
                        encoder,
                        "admin2-m65-" + loginSuffix + "@factory.com",
                        ActorRole.ONBOARDING_ADMIN,
                        "admin2-m65-" + loginSuffix));
    }

    public static String llmJson(
            String summary, List<ProposedAction> actions, List<String> evidence) {
        StringBuilder actionsJson = new StringBuilder("[");
        for (int i = 0; i < actions.size(); i++) {
            ProposedAction a = actions.get(i);
            if (i > 0) {
                actionsJson.append(',');
            }
            actionsJson.append(
                    """
                    {"tagCode":"%s","proposedValue":%s,"rationale":"%s","expectedEffect":"%s"}
                    """
                            .formatted(
                                    a.tagCode(),
                                    a.proposedValue() instanceof Number n ? n.toString() : "\"" + a.proposedValue() + "\"",
                                    escape(a.rationale()),
                                    escape(a.expectedEffect())));
        }
        actionsJson.append(']');
        StringBuilder evidenceJson = new StringBuilder("[");
        for (int i = 0; i < evidence.size(); i++) {
            if (i > 0) {
                evidenceJson.append(',');
            }
            evidenceJson.append("\"").append(escape(evidence.get(i))).append("\"");
        }
        evidenceJson.append(']');
        return """
                {"summaryText":"%s","confidenceScore":0.85,"evidenceCited":%s,"proposedActions":%s}
                """
                .formatted(escape(summary), evidenceJson, actionsJson);
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public static BatchSuggestionModelClient.ModelSuggestionOutput defaultValidLlmOutput() {
        String json =
                llmJson(
                        "Consider easing inlet valve.",
                        List.of(new ProposedAction(
                                "VALVE_101_POS", 55.0, "Slow heat ramp", "Reduce overshoot")),
                        List.of("REACTOR_TEMP_C trend"));
        return new BatchSuggestionModelClient.ModelSuggestionOutput(
                null, null, List.of(), List.of(), json);
    }

    public static void seedWritableValveLive(LatestTagCache latestTagCache, double valvePosition) {
        Instant ts = Instant.now();
        latestTagCache.put(
                LatestTagState.initial(
                        "INDORE",
                        "LINE-01",
                        "VALVE_101_POS",
                        valvePosition,
                        "GOOD",
                        ts,
                        AlarmSeverity.NONE,
                        null));
        latestTagCache.put(
                LatestTagState.initial(
                        "INDORE",
                        "LINE-01",
                        "REACTOR_TEMP_C",
                        72.0,
                        "GOOD",
                        ts,
                        AlarmSeverity.NONE,
                        null));
    }

    public static void upsertLineProcess(MockMvc adminMvc) throws Exception {
        adminMvc.perform(put("/api/recipes/context/lines/INDORE/LINE-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"processType":"API Reactor","unitOperations":"Heat"}
                                """))
                .andReturn();
    }

    public static void upsertValveSemantics(MockMvc adminMvc, java.util.UUID tagId, boolean withControlEffects)
            throws Exception {
        String body = withControlEffects
                ? """
                {
                  "signalRole":"MV",
                  "controlEffects":[{"targetTagCode":"REACTOR_TEMP_C","direction":"DIRECT","deadTimeSec":12.0}],
                  "operatingNotes":"contact shift.lead@factory.com"
                }
                """
                : """
                {"signalRole":"MV","controlEffects":[],"operatingNotes":"valve mv"}
                """;
        adminMvc.perform(put("/api/recipes/context/tags/" + tagId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andReturn();
    }

    @TestConfiguration
    public static class StubLlmConfiguration {
        @Bean
        @Primary
        BatchSuggestionModelClient stubBatchSuggestionModelClient() {
            return request -> {
                LLM_INVOCATIONS.incrementAndGet();
                try {
                    return LLM_STUB.get().get();
                } catch (ModelClientException ex) {
                    throw ex;
                } catch (RuntimeException ex) {
                    throw ex;
                } catch (Exception ex) {
                    throw new ModelClientException(ModelClientException.Reason.UNAVAILABLE, ex.getMessage());
                }
            };
        }
    }
}