package com.factory.central.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

@Tag("SF-ACCESS")
class AccessPolicyTest {

    @Test
    void operatorAndSupervisorCanWriteCommandsOnly() {
        ActorContext operator = new ActorContext("op", "Op", ActorRole.OPERATOR);
        ActorContext supervisor = new ActorContext("sup", "Sup", ActorRole.SUPERVISOR);

        assertThat(AccessPolicy.evaluate(AccessAction.COMMAND_WRITE, new ActorResolution.Resolved(operator)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.COMMAND_WRITE, new ActorResolution.Resolved(supervisor)))
                .isInstanceOf(AccessPolicy.Allow.class);

        assertDenied(
                AccessPolicy.evaluate(AccessAction.REGISTRY_WRITE, new ActorResolution.Resolved(operator)),
                HttpStatus.FORBIDDEN);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.AUTHENTICATED_READ, new ActorResolution.EdgeSite(UUID.randomUUID(), "INDORE")),
                HttpStatus.FORBIDDEN);
    }

    @Test
    void onboardingAdminCanManageRegistryActorsAndProbeOnly() {
        ActorContext admin = new ActorContext("admin", "Admin", ActorRole.ONBOARDING_ADMIN);

        assertThat(AccessPolicy.evaluate(AccessAction.REGISTRY_WRITE, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.TELEMETRY_INGEST, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.COMMAND_WRITE, new ActorResolution.Resolved(admin)),
                HttpStatus.FORBIDDEN);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.EDGE_CONFIG_READ, new ActorResolution.Resolved(admin)),
                HttpStatus.FORBIDDEN);
    }

    @Test
    void viewerAndAnonymousAreDeniedWrites() {
        ActorContext viewer = new ActorContext("viewer", "Viewer", ActorRole.VIEWER);

        assertDenied(
                AccessPolicy.evaluate(AccessAction.COMMAND_WRITE, new ActorResolution.Resolved(viewer)),
                HttpStatus.FORBIDDEN);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.COMMAND_WRITE, new ActorResolution.Anonymous()),
                HttpStatus.UNAUTHORIZED);
        assertThat(AccessPolicy.evaluate(AccessAction.AUTHENTICATED_READ, new ActorResolution.Resolved(viewer)))
                .isInstanceOf(AccessPolicy.Allow.class);
    }

    @Test
    void edgeSiteTokenBoundToConfigSite() {
        ActorResolution.EdgeSite indore = new ActorResolution.EdgeSite(UUID.randomUUID(), "INDORE");
        assertThat(AccessPolicy.evaluateEdgeConfig(AccessAction.EDGE_CONFIG_READ, indore, "INDORE"))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluateEdgeConfig(AccessAction.EDGE_CONFIG_READ, indore, "PUNE"),
                HttpStatus.FORBIDDEN);
        assertThat(AccessPolicy.evaluate(AccessAction.EDGE_CONFIG_READ, indore)).isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.COMMAND_WRITE, indore), HttpStatus.FORBIDDEN);
    }

    @Test
    void logbookRoleMatrix() {
        ActorContext viewer = new ActorContext("viewer", "Viewer", ActorRole.VIEWER);
        ActorContext operator = new ActorContext("op", "Op", ActorRole.OPERATOR);
        ActorContext admin = new ActorContext("admin", "Admin", ActorRole.ONBOARDING_ADMIN);

        assertThat(AccessPolicy.evaluate(AccessAction.LOGBOOK_READ, new ActorResolution.Resolved(viewer)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.LOGBOOK_ADMIN, new ActorResolution.Resolved(viewer)),
                HttpStatus.FORBIDDEN);
        assertThat(AccessPolicy.evaluate(AccessAction.LOGBOOK_WRITE, new ActorResolution.Resolved(operator)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.LOGBOOK_ADMIN, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.LOGBOOK_READ, new ActorResolution.EdgeSite(UUID.randomUUID(), "INDORE")),
                HttpStatus.FORBIDDEN);
    }

    @Test
    void batchAiReadAllowedForAllRolesAdminOnlyForMutations() {
        ActorContext viewer = new ActorContext("viewer", "Viewer", ActorRole.VIEWER);
        ActorContext operator = new ActorContext("op", "Op", ActorRole.OPERATOR);
        ActorContext supervisor = new ActorContext("sup", "Sup", ActorRole.SUPERVISOR);
        ActorContext admin = new ActorContext("admin", "Admin", ActorRole.ONBOARDING_ADMIN);

        assertThat(AccessPolicy.evaluate(AccessAction.BATCH_AI_READ, new ActorResolution.Resolved(viewer)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.BATCH_AI_READ, new ActorResolution.Resolved(operator)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.BATCH_AI_READ, new ActorResolution.Resolved(supervisor)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.BATCH_AI_ADMIN, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.BATCH_AI_ADMIN, new ActorResolution.Resolved(viewer)),
                HttpStatus.FORBIDDEN);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.BATCH_AI_READ, new ActorResolution.EdgeSite(UUID.randomUUID(), "INDORE")),
                HttpStatus.FORBIDDEN);
    }

    @Test
    void recipeAndBatchRoleMatrix() {
        ActorContext viewer = new ActorContext("viewer", "Viewer", ActorRole.VIEWER);
        ActorContext operator = new ActorContext("op", "Op", ActorRole.OPERATOR);
        ActorContext supervisor = new ActorContext("sup", "Sup", ActorRole.SUPERVISOR);
        ActorContext admin = new ActorContext("admin", "Admin", ActorRole.ONBOARDING_ADMIN);

        assertThat(AccessPolicy.evaluate(AccessAction.RECIPE_READ, new ActorResolution.Resolved(viewer)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.RECIPE_WRITE, new ActorResolution.Resolved(viewer)),
                HttpStatus.FORBIDDEN);
        assertThat(AccessPolicy.evaluate(AccessAction.BATCH_OPERATE, new ActorResolution.Resolved(operator)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.RECIPE_WRITE, new ActorResolution.Resolved(operator)),
                HttpStatus.FORBIDDEN);
        assertThat(AccessPolicy.evaluate(AccessAction.RECIPE_WRITE, new ActorResolution.Resolved(supervisor)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.RECIPE_APPROVE, new ActorResolution.Resolved(supervisor)),
                HttpStatus.FORBIDDEN);
        assertThat(AccessPolicy.evaluate(AccessAction.RECIPE_APPROVE, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.BATCH_OPERATE, new ActorResolution.Resolved(admin)),
                HttpStatus.FORBIDDEN);

        assertThat(AccessPolicy.evaluate(AccessAction.HMI_READ, new ActorResolution.Resolved(viewer)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.HMI_WRITE, new ActorResolution.Resolved(viewer)),
                HttpStatus.FORBIDDEN);
        assertThat(AccessPolicy.evaluate(AccessAction.HMI_WRITE, new ActorResolution.Resolved(supervisor)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.HMI_PUBLISH, new ActorResolution.Resolved(supervisor)),
                HttpStatus.FORBIDDEN);
        assertThat(AccessPolicy.evaluate(AccessAction.HMI_PUBLISH, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
    }

    @Test
    void shiftReportReadForAllRolesAdminForMutationsOnly() {
        ActorContext viewer = new ActorContext("viewer", "Viewer", ActorRole.VIEWER);
        ActorContext operator = new ActorContext("op", "Op", ActorRole.OPERATOR);
        ActorContext admin = new ActorContext("admin", "Admin", ActorRole.ONBOARDING_ADMIN);

        assertThat(AccessPolicy.evaluate(AccessAction.SHIFT_REPORT_READ, new ActorResolution.Resolved(viewer)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.SHIFT_REPORT_READ, new ActorResolution.Resolved(operator)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(AccessAction.SHIFT_REPORT_ADMIN, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.SHIFT_REPORT_ADMIN, new ActorResolution.Resolved(viewer)),
                HttpStatus.FORBIDDEN);
        assertDenied(
                AccessPolicy.evaluate(
                        AccessAction.SHIFT_REPORT_READ, new ActorResolution.EdgeSite(UUID.randomUUID(), "INDORE")),
                HttpStatus.FORBIDDEN);
    }

    @Test
    void supervisorAndOnboardingAdminCanApproveCriticalWrites() {
        ActorContext supervisor = new ActorContext("sup", "Sup", ActorRole.SUPERVISOR);
        ActorContext admin = new ActorContext("admin", "Admin", ActorRole.ONBOARDING_ADMIN);
        ActorContext operator = new ActorContext("op", "Op", ActorRole.OPERATOR);

        assertThat(AccessPolicy.evaluate(
                        AccessAction.CRITICAL_WRITE_APPROVE, new ActorResolution.Resolved(supervisor)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertThat(AccessPolicy.evaluate(
                        AccessAction.CRITICAL_WRITE_APPROVE, new ActorResolution.Resolved(admin)))
                .isInstanceOf(AccessPolicy.Allow.class);
        assertDenied(
                AccessPolicy.evaluate(AccessAction.CRITICAL_WRITE_APPROVE, new ActorResolution.Resolved(operator)),
                HttpStatus.FORBIDDEN);
    }

    private static void assertDenied(AccessPolicy.Decision decision, HttpStatus status) {
        assertThat(decision).isInstanceOf(AccessPolicy.Deny.class);
        AccessPolicy.Deny deny = (AccessPolicy.Deny) decision;
        assertThat(deny.status()).isEqualTo(status);
    }
}