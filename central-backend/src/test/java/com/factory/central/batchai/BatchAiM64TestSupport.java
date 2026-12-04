package com.factory.central.batchai;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthTestSupport;
import com.factory.central.batchai.domain.PhaseSummaryStatus;
import com.factory.central.recipe.RecipeM61TestSupport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.f4b6a3.uuid.UuidCreator;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

public abstract class BatchAiM64TestSupport extends RecipeM61TestSupport {

    private static final ObjectMapper TELEMETRY_JSON = new ObjectMapper();

    public record M64RecipeSetup(String recipeVersionId, UUID heatPhaseId, UUID holdPhaseId) {}

    public record BatchIds(UUID batchId, String batchIdText) {}

    protected static void purgeLogbookReadings(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM logbook_reading_correction");
        jdbc.update("DELETE FROM logbook_correction_request");
        jdbc.update("DELETE FROM logbook_reading");
    }

    protected static M64RecipeSetup createHeatHoldRecipe(
            MockMvc adminMvc, MockMvc admin2Mvc, ObjectMapper objectMapper) throws Exception {
        return createHeatHoldRecipe(adminMvc, admin2Mvc, objectMapper, "M64-" + UuidCreator.getTimeOrderedEpoch());
    }

    protected static M64RecipeSetup createHeatHoldRecipe(
            MockMvc adminMvc, MockMvc admin2Mvc, ObjectMapper objectMapper, String recipeCode) throws Exception {
        MvcResult recipe = adminMvc.perform(post("/api/recipes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {"siteId":"INDORE","lineId":"LINE-01","code":"%s","name":"M64 Golden Recipe"}
                                """
                                        .formatted(recipeCode)))
                .andExpect(status().isCreated())
                .andReturn();
        String recipeId = objectMapper.readTree(recipe.getResponse().getContentAsString()).get("id").asText();
        MvcResult version = adminMvc.perform(post("/api/recipes/" + recipeId + "/versions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isCreated())
                .andReturn();
        String versionId = objectMapper.readTree(version.getResponse().getContentAsString()).get("id").asText();
        MvcResult heat = adminMvc.perform(post("/api/recipes/versions/" + versionId + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":1,"phaseCode":"HEAT","name":"Heat",
                                  "targetSetpoints":[{"tagCode":"REACTOR_TEMP_C","targetValue":80.0,"tolerance":2.0}],
                                  "allowedManipulatedTags":["VALVE_101_POS"]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID heatPhaseId =
                UUID.fromString(objectMapper.readTree(heat.getResponse().getContentAsString()).get("id").asText());
        MvcResult hold = adminMvc.perform(post("/api/recipes/versions/" + versionId + "/phases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "sequenceOrder":2,"phaseCode":"HOLD","name":"Hold",
                                  "targetSetpoints":[],"allowedManipulatedTags":[]
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        UUID holdPhaseId =
                UUID.fromString(objectMapper.readTree(hold.getResponse().getContentAsString()).get("id").asText());
        admin2Mvc.perform(post("/api/recipes/versions/" + versionId + "/approve")).andExpect(status().isOk());
        return new M64RecipeSetup(versionId, heatPhaseId, holdPhaseId);
    }

    protected static BatchIds startRunningBatch(MockMvc operatorMvc, ObjectMapper objectMapper, String versionId, String code)
            throws Exception {
        MvcResult created = operatorMvc.perform(post("/api/batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(
                                """
                                {
                                  "siteId":"INDORE","lineId":"LINE-01","recipeVersionId":"%s",
                                  "batchCode":"%s","startImmediately":true
                                }
                                """
                                        .formatted(versionId, code)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = objectMapper.readTree(created.getResponse().getContentAsString());
        String text = body.get("id").asText();
        return new BatchIds(UUID.fromString(text), text);
    }

    protected static Instant phaseWindowStart(JdbcTemplate jdbc, UUID batchId) {
        return jdbc.queryForObject(
                """
                SELECT transitioned_at FROM batch_phase_history
                 WHERE batch_run_id = ?::uuid
                 ORDER BY transitioned_at ASC LIMIT 1
                """,
                Timestamp.class,
                batchId)
                .toInstant();
    }

    protected static void insertTelemetry(
            JdbcTemplate jdbc,
            String siteId,
            String lineId,
            String tagCode,
            Instant time,
            double numericValue,
            String quality) {
        jdbc.update(
                """
                INSERT INTO telemetry_history (time, site_id, line_id, tag_code, numeric_value, quality)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                OffsetDateTime.ofInstant(time, ZoneOffset.UTC),
                siteId,
                lineId,
                tagCode,
                numericValue,
                quality);
    }

    protected static void insertTelemetryNan(JdbcTemplate jdbc, String siteId, String lineId, String tagCode, Instant time) {
        jdbc.update(
                """
                INSERT INTO telemetry_history (time, site_id, line_id, tag_code, numeric_value, quality)
                VALUES (?, ?, ?, ?, 'NaN'::double precision, 'GOOD')
                """,
                OffsetDateTime.ofInstant(time, ZoneOffset.UTC),
                siteId,
                lineId,
                tagCode);
    }

    protected static void insertSignalMetric(
            JdbcTemplate jdbc,
            UUID batchId,
            String siteId,
            String lineId,
            String tagCode,
            Instant capturedAt,
            boolean valid,
            Double filtered,
            Double d1,
            Double d2,
            Double r2) {
        jdbc.update(
                """
                INSERT INTO batch_signal_metrics (
                    id, batch_run_id, site_id, line_id, tag_code, captured_at,
                    filtered_value, d1_value, d2_value, r2, sample_count, window_sec, valid)
                VALUES (?, ?::uuid, ?, ?, ?, ?, ?, ?, ?, ?, 10, 30, ?)
                """,
                UuidCreator.getTimeOrderedEpoch(),
                batchId,
                siteId,
                lineId,
                tagCode,
                Timestamp.from(capturedAt),
                filtered,
                d1,
                d2,
                r2,
                valid);
    }

    protected static void insertCommandAudit(
            JdbcTemplate jdbc,
            UUID batchId,
            String siteId,
            String lineId,
            String tagCode,
            Instant createdAt,
            String status,
            String previousValue,
            String requestedValue,
            String appliedValue) {
        insertCommandAudit(
                jdbc,
                batchId,
                siteId,
                lineId,
                tagCode,
                createdAt,
                status,
                previousValue,
                requestedValue,
                appliedValue,
                "operator-m64@factory.com");
    }

    protected static void insertCommandAudit(
            JdbcTemplate jdbc,
            UUID batchId,
            String siteId,
            String lineId,
            String tagCode,
            Instant createdAt,
            String status,
            String previousValue,
            String requestedValue,
            String appliedValue,
            String requestedBy) {
        jdbc.update(
                """
                INSERT INTO command_audit_logs (
                    command_id, site_id, line_id, tag_code, previous_value, requested_value, applied_value,
                    requested_by, reason, status, origin_type, batch_run_id, created_at)
                VALUES (?::uuid, ?, ?, ?, ?, ?, ?, ?, 'm64-it', ?, 'OPERATOR', ?::uuid, ?)
                """,
                UUID.randomUUID(),
                siteId,
                lineId,
                tagCode,
                previousValue,
                requestedValue,
                appliedValue,
                requestedBy,
                status,
                batchId,
                Timestamp.from(createdAt));
    }

    protected static void insertLogbookReading(
            JdbcTemplate jdbc,
            UUID equipmentId,
            UUID parameterId,
            String siteId,
            String lineId,
            Instant recordedAt,
            String valueText,
            String recordedBy,
            String idempotencyKey) {
        jdbc.update(
                """
                INSERT INTO logbook_reading (
                  id, site_id, line_id, equipment_id, parameter_id, value_text, recorded_by, recorded_at, idempotency_key
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UuidCreator.getTimeOrderedEpoch(),
                siteId,
                lineId,
                equipmentId,
                parameterId,
                valueText,
                recordedBy,
                Timestamp.from(recordedAt),
                idempotencyKey);
    }

    protected static void insertFinalizedPhaseSummary(
            JdbcTemplate jdbc,
            UUID batchId,
            UUID recipeVersionId,
            UUID phaseId,
            String phaseCode,
            int sequenceOrder,
            double durationSec,
            double reactorTempMean,
            String telemetryJson,
            String commandJson) {
        if (telemetryJson == null) {
            telemetryJson = telemetryStatsJson(reactorTempMean, null, durationSec);
        }
        if (commandJson == null) {
            commandJson =
                    """
                    {"totalInterventions":0,"totalDispatched":0,"totalRejected":0,"byTag":{}}
                    """;
        }
        jdbc.update(
                """
                INSERT INTO batch_phase_summary (
                    id, batch_run_id, recipe_version_id, phase_id, site_id, line_id, phase_code, sequence_order,
                    extraction_status, window_start, window_end, duration_sec,
                    telemetry_stats_jsonb, command_stats_jsonb, logbook_snapshot_jsonb,
                    logbook_reading_count, logbook_truncated, extracted_at, finalized_at)
                VALUES (
                    ?::uuid, ?::uuid, ?::uuid, ?::uuid, 'INDORE', 'LINE-01', ?, ?,
                    ?, now() - interval '2 hours', now() - interval '1 hour', ?,
                    CAST(? AS jsonb), CAST(? AS jsonb), '[]'::jsonb,
                    0, false, now(), now())
                """,
                UuidCreator.getTimeOrderedEpoch(),
                batchId,
                recipeVersionId,
                phaseId,
                phaseCode,
                sequenceOrder,
                PhaseSummaryStatus.FINALIZED.name(),
                durationSec,
                telemetryJson,
                commandJson);
    }

    protected static MockMvc viewerMvc(
            MockMvc springMvc,
            org.springframework.web.context.WebApplicationContext ctx,
            com.factory.central.access.ActorRepository actors,
            org.springframework.security.crypto.password.PasswordEncoder encoder)
            throws Exception {
        return mvc(
                ctx,
                seedAndLogin(springMvc, ctx, actors, encoder, "viewer-m64@factory.com", ActorRole.VIEWER, "viewer-m64"));
    }

    protected static MockMvc supervisorMvc(
            MockMvc springMvc,
            org.springframework.web.context.WebApplicationContext ctx,
            com.factory.central.access.ActorRepository actors,
            org.springframework.security.crypto.password.PasswordEncoder encoder)
            throws Exception {
        return mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actors,
                        encoder,
                        "supervisor-m64@factory.com",
                        ActorRole.SUPERVISOR,
                        "supervisor-m64"));
    }

    protected static MockMvc operatorMvc(
            MockMvc springMvc,
            org.springframework.web.context.WebApplicationContext ctx,
            com.factory.central.access.ActorRepository actors,
            org.springframework.security.crypto.password.PasswordEncoder encoder)
            throws Exception {
        return mvc(
                ctx,
                seedAndLogin(
                        springMvc,
                        ctx,
                        actors,
                        encoder,
                        "operator-m64@factory.com",
                        ActorRole.OPERATOR,
                        "operator-m64"));
    }

    protected static String goldenCreateBody(UUID recipeVersionId, String name, List<UUID> sourceBatchIds, boolean activate) {
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < sourceBatchIds.size(); i++) {
            if (i > 0) {
                ids.append(',');
            }
            ids.append('"').append(sourceBatchIds.get(i)).append('"');
        }
        return """
                {"recipeVersionId":"%s","name":"%s","sourceBatchIds":[%s],"activate":%s}
                """
                .formatted(recipeVersionId, name, ids, activate);
    }

    protected static String telemetryStatsJson(double mean, Double valveMean, double durationForRatio) {
        try {
            double ratio = durationForRatio > 0 ? 0.25 : 0.0;
            Map<String, Object> stats = new LinkedHashMap<>();
            stats.put("REACTOR_TEMP_C", reactorTelemetryMap(mean, durationForRatio, ratio));
            if (valveMean != null) {
                stats.put("VALVE_101_POS", valveTelemetryMap(valveMean));
            }
            return TELEMETRY_JSON.writeValueAsString(stats);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static Map<String, Object> reactorTelemetryMap(double mean, double durationForRatio, double ratio) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("tagCode", "REACTOR_TEMP_C");
        row.put("unit", "C");
        row.put("sampleCount", 5L);
        row.put("min", mean - 2);
        row.put("max", mean + 2);
        row.put("mean", mean);
        row.put("firstValue", mean - 2);
        row.put("lastValue", mean);
        row.put("targetValue", 80.0);
        row.put("tolerance", 2.0);
        row.put("timeAtTargetSec", durationForRatio * 0.25);
        row.put("timeAtTargetRatio", ratio);
        row.put("overshoot", 1.0);
        row.put("peakAbsD1", 2.4);
        row.put("peakAbsD2", 0.3);
        row.put("meanD1", 0.1);
        row.put("meanD2", -0.1);
        row.put("validDerivativeCount", 2L);
        row.put("meanR2", 0.9);
        return row;
    }

    private static Map<String, Object> valveTelemetryMap(double valveMean) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("tagCode", "VALVE_101_POS");
        row.put("unit", "%");
        row.put("sampleCount", 1L);
        row.put("min", valveMean);
        row.put("max", valveMean);
        row.put("mean", valveMean);
        row.put("firstValue", valveMean);
        row.put("lastValue", valveMean);
        row.put("validDerivativeCount", 0L);
        return row;
    }

    protected static void completeBatch(MockMvc operatorMvc, String batchId) throws Exception {
        operatorMvc.perform(post("/api/batches/" + batchId + "/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
    }

    protected static void transitionToPhase(MockMvc operatorMvc, String batchId, UUID toPhaseId) throws Exception {
        operatorMvc.perform(post("/api/batches/" + batchId + "/phases/transition")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"toPhaseId\":\"" + toPhaseId + "\"}"))
                .andExpect(status().isOk());
    }

    protected static MockMvc unauthenticatedMvc(org.springframework.web.context.WebApplicationContext ctx) {
        return AuthTestSupport.secureMvc(ctx);
    }

    protected static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder withLegacySetupToken(
            org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder) {
        return builder.header(AuthTestSupport.LEGACY_SETUP_HEADER, "legacy-setup-token");
    }
}