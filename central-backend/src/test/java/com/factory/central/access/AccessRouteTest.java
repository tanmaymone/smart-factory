package com.factory.central.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-ACCESS")
class AccessRouteTest {

    @Test
    void classifiesOpenAndGatedRoutes() {
        assertThat(AccessRoute.classify("POST", "/api/auth/login")).contains(AccessAction.OPEN);
        assertThat(AccessRoute.classify("GET", "/api/auth/me")).contains(AccessAction.AUTHENTICATED_READ);
        assertThat(AccessRoute.classify("GET", "/api/registry/sites")).contains(AccessAction.AUTHENTICATED_READ);
        assertThat(AccessRoute.match("GET", "/api/edge/INDORE/config"))
                .contains(new AccessRouteMatch(AccessAction.EDGE_CONFIG_READ, Optional.of("INDORE")));
        assertThat(AccessRoute.classify("GET", "/api/commands/audit")).contains(AccessAction.AUTHENTICATED_READ);
        assertThat(AccessRoute.classify("POST", "/api/telemetry/ingest")).contains(AccessAction.TELEMETRY_INGEST);
        assertThat(AccessRoute.classify("GET", "/api/stream/telemetry")).contains(AccessAction.AUTHENTICATED_READ);
        assertThat(AccessRoute.classify("GET", "/actuator/health")).contains(AccessAction.OPEN);
        assertThat(AccessRoute.classify("GET", "/actuator/prometheus")).contains(AccessAction.OPEN);
        assertThat(AccessRoute.classify("POST", "/actuator/prometheus")).isEmpty();
        assertThat(AccessRoute.classify("GET", "/actuator/env")).isEmpty();

        assertThat(AccessRoute.classify("POST", "/api/registry/sites")).contains(AccessAction.REGISTRY_WRITE);
        assertThat(AccessRoute.classify("POST", "/api/commands")).contains(AccessAction.COMMAND_WRITE);
        assertThat(AccessRoute.classify("GET", "/api/commands/approvals")).contains(AccessAction.AUTHENTICATED_READ);
        assertThat(AccessRoute.classify(
                        "POST",
                        "/api/commands/approvals/550e8400-e29b-41d4-a716-446655440000/approve"))
                .contains(AccessAction.CRITICAL_WRITE_APPROVE);
        assertThat(AccessRoute.classify(
                        "POST",
                        "/api/commands/approvals/550e8400-e29b-41d4-a716-446655440000/reject"))
                .contains(AccessAction.CRITICAL_WRITE_APPROVE);
        assertThat(AccessRoute.classify("GET", "/api/access/actors")).contains(AccessAction.ACTOR_ADMIN);
        assertThat(AccessRoute.classify("POST", "/api/onboarding/probe")).contains(AccessAction.ONBOARDING_PROBE);
        assertThat(AccessRoute.classify("GET", "/api/onboarding/templates")).contains(AccessAction.AUTHENTICATED_READ);
        assertThat(AccessRoute.classify("GET", "/api/onboarding/checklist")).contains(AccessAction.AUTHENTICATED_READ);

        assertThat(AccessRoute.classify("GET", "/api/logbook/equipment/by-qr/550e8400-e29b-41d4-a716-446655440000"))
                .contains(AccessAction.LOGBOOK_READ);
        assertThat(AccessRoute.classify("GET", "/api/logbook/admin/equipment")).contains(AccessAction.LOGBOOK_ADMIN);
        assertThat(AccessRoute.classify("POST", "/api/logbook/field/credentials/register/options"))
                .contains(AccessAction.OPEN);
        assertThat(AccessRoute.classify("POST", "/api/logbook/field/auth/challenge")).contains(AccessAction.OPEN);
        assertThat(AccessRoute.classify("POST", "/api/logbook/field/auth/verify")).contains(AccessAction.OPEN);
        assertThat(AccessRoute.classify("POST", "/api/logbook/readings")).contains(AccessAction.LOGBOOK_WRITE);
        assertThat(AccessRoute.classify("GET", "/api/logbook/readings/history")).contains(AccessAction.LOGBOOK_READ);
        assertThat(AccessRoute.classify("GET", "/api/logbook/readings/series")).contains(AccessAction.LOGBOOK_READ);
        assertThat(AccessRoute.classify("GET", "/api/logbook/readings/550e8400-e29b-41d4-a716-446655440000/evidence"))
                .contains(AccessAction.LOGBOOK_READ);
        assertThat(AccessRoute.classify("HEAD", "/api/logbook/readings/550e8400-e29b-41d4-a716-446655440000/evidence"))
                .contains(AccessAction.LOGBOOK_READ);
        assertThat(AccessRoute.classify("POST", "/api/logbook/readings/550e8400-e29b-41d4-a716-446655440000/evidence"))
                .isEmpty();
        assertThat(AccessRoute.classify("GET", "/api/logbook/readings/history/extra/evidence")).isEmpty();
        assertThat(AccessRoute.classify("GET", "/api/logbook/monitor/overview")).contains(AccessAction.LOGBOOK_READ);
        assertThat(AccessRoute.classify("GET", "/api/logbook/shift-timeline")).contains(AccessAction.LOGBOOK_READ);
        assertThat(AccessRoute.classify("GET", "/api/logbook/admin/active-tags")).contains(AccessAction.LOGBOOK_ADMIN);
        assertThat(AccessRoute.classify("POST", "/api/logbook/admin/parameters/from-active-tags"))
                .contains(AccessAction.LOGBOOK_ADMIN);
        assertThat(AccessRoute.classify("GET", "/api/logbook/admin/qr/550e8400-e29b-41d4-a716-446655440000.png"))
                .contains(AccessAction.LOGBOOK_ADMIN);
        assertThat(AccessRoute.classify("GET", "/api/logbook/admin/qr/batch")).contains(AccessAction.LOGBOOK_ADMIN);
        assertThat(AccessRoute.classify("POST", "/api/logbook/correction-requests"))
                .contains(AccessAction.LOGBOOK_CORRECTION_REQUEST);
        assertThat(AccessRoute.classify("GET", "/api/logbook/admin/correction-requests"))
                .contains(AccessAction.LOGBOOK_CORRECTION_APPROVE);
        assertThat(AccessRoute.classify(
                        "POST",
                        "/api/logbook/admin/correction-requests/550e8400-e29b-41d4-a716-446655440000/approve"))
                .contains(AccessAction.LOGBOOK_CORRECTION_APPROVE);
        assertThat(AccessRoute.classify("GET", "/api/logbook/admin/assignments"))
                .contains(AccessAction.LOGBOOK_ADMIN);
        assertThat(AccessRoute.classify("GET", "/api/logbook/admin/audit"))
                .contains(AccessAction.LOGBOOK_ADMIN);
        assertThat(AccessRoute.classify(
                        "PATCH",
                        "/api/logbook/admin/areas/550e8400-e29b-41d4-a716-446655440000"))
                .contains(AccessAction.LOGBOOK_ADMIN);

        assertThat(AccessRoute.classify("GET", "/api/recipes/context/lines/INDORE/LINE-01"))
                .contains(AccessAction.RECIPE_READ);
        assertThat(AccessRoute.classify("PUT", "/api/recipes/context/lines/INDORE/LINE-01"))
                .contains(AccessAction.RECIPE_WRITE);
        assertThat(AccessRoute.classify("POST", "/api/recipes/versions/550e8400-e29b-41d4-a716-446655440000/approve"))
                .contains(AccessAction.RECIPE_APPROVE);
        assertThat(AccessRoute.classify("GET", "/api/hmi/screens")).contains(AccessAction.HMI_READ);
        assertThat(AccessRoute.classify("POST", "/api/hmi/screens")).contains(AccessAction.HMI_WRITE);
        assertThat(AccessRoute.classify(
                        "POST",
                        "/api/hmi/screens/550e8400-e29b-41d4-a716-446655440000/versions/660e8400-e29b-41d4-a716-446655440001/publish"))
                .contains(AccessAction.HMI_PUBLISH);
        assertThat(AccessRoute.classify(
                        "POST",
                        "/api/hmi/screens/550e8400-e29b-41d4-a716-446655440000/versions/660e8400-e29b-41d4-a716-446655440001/republish"))
                .contains(AccessAction.HMI_PUBLISH);
        assertThat(AccessRoute.classify("GET", "/api/batch-ai/golden-profiles")).contains(AccessAction.BATCH_AI_READ);
        assertThat(AccessRoute.classify(
                        "POST",
                        "/api/batch-ai/batches/550e8400-e29b-41d4-a716-446655440000/phase-summaries/extract"))
                .contains(AccessAction.BATCH_AI_ADMIN);
        assertThat(AccessRoute.classify("POST", "/api/batch-ai/golden-profiles"))
                .contains(AccessAction.BATCH_AI_ADMIN);
        assertThat(AccessRoute.classify(
                        "POST",
                        "/api/batch-ai/golden-profiles/550e8400-e29b-41d4-a716-446655440000/activate"))
                .contains(AccessAction.BATCH_AI_ADMIN);

        assertThat(AccessRoute.classify("POST", "/api/batches")).contains(AccessAction.BATCH_OPERATE);
        assertThat(AccessRoute.classify("GET", "/api/batches/550e8400-e29b-41d4-a716-446655440000"))
                .contains(AccessAction.RECIPE_READ);
        assertThat(AccessRoute.classify(
                        "GET",
                        "/api/batches/550e8400-e29b-41d4-a716-446655440000/signals/live"))
                .contains(AccessAction.RECIPE_READ);
        assertThat(AccessRoute.classify("PUT", "/api/recipes/automation-policy/INDORE/LINE-01"))
                .contains(AccessAction.AUTOMATION_POLICY_WRITE);
        assertThat(AccessRoute.classify("PUT", "/api/batches/550e8400-e29b-41d4-a716-446655440000/automation"))
                .contains(AccessAction.BATCH_OPERATE);
        assertThat(AccessRoute.classify(
                        "GET",
                        "/api/batches/550e8400-e29b-41d4-a716-446655440000/rule-executions"))
                .contains(AccessAction.RECIPE_READ);
    }

    @Test
    void normalizesTrailingAndDoubleSlashes() {
        assertThat(AccessRoute.classify("POST", "/api/registry/sites/")).contains(AccessAction.REGISTRY_WRITE);
        assertThat(AccessRoute.classify("POST", "/api//registry/sites")).contains(AccessAction.REGISTRY_WRITE);
    }

    @Test
    void leavesUnmatchedPathsOpenToSpring() {
        assertThat(AccessRoute.classify("POST", "/api/does-not-exist")).isEqualTo(Optional.empty());
        assertThat(AccessRoute.classify("GET", "/api/edge/INDORE/config/extra")).isEqualTo(Optional.empty());
        assertThat(AccessRoute.classify("POST", "/api/edge/INDORE/config")).isEqualTo(Optional.empty());
    }
}