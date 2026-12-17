package com.factory.central.access;

import org.springframework.http.HttpStatus;

public final class AccessPolicy {

    public static final String UNAUTHENTICATED_MESSAGE = "Authentication required or actor not recognized";
    public static final String FORBIDDEN_MESSAGE = "Actor role is not permitted for this operation";

    private AccessPolicy() {}

    public sealed interface Decision permits Allow, Deny {}

    public record Allow(ActorContext actor) implements Decision {}

    public record Deny(HttpStatus status, String code, String message) implements Decision {}

    public static Decision evaluate(AccessAction action, ActorResolution resolution) {
        return switch (resolution) {
            case ActorResolution.Rejected ignored ->
                    new Deny(HttpStatus.UNAUTHORIZED, AccessErrorCode.UNAUTHENTICATED, UNAUTHENTICATED_MESSAGE);
            case ActorResolution.Anonymous ignored -> evaluateAnonymous(action);
            case ActorResolution.EdgeSite edge -> evaluateEdge(action, edge);
            case ActorResolution.Resolved resolved -> evaluateActor(action, resolved.actor());
        };
    }

    public static Decision evaluateEdgeConfig(
            AccessAction action, ActorResolution resolution, String targetSiteId) {
        if (action != AccessAction.EDGE_CONFIG_READ) {
            return evaluate(action, resolution);
        }
        return switch (resolution) {
            case ActorResolution.Rejected ignored ->
                    new Deny(HttpStatus.UNAUTHORIZED, AccessErrorCode.UNAUTHENTICATED, UNAUTHENTICATED_MESSAGE);
            case ActorResolution.Anonymous ignored ->
                    new Deny(HttpStatus.UNAUTHORIZED, AccessErrorCode.UNAUTHENTICATED, UNAUTHENTICATED_MESSAGE);
            case ActorResolution.Resolved ignored ->
                    new Deny(HttpStatus.FORBIDDEN, AccessErrorCode.FORBIDDEN, FORBIDDEN_MESSAGE);
            case ActorResolution.EdgeSite edge -> {
                if (targetSiteId == null
                        || targetSiteId.isBlank()
                        || !edge.siteId().equals(targetSiteId)) {
                    yield new Deny(
                            HttpStatus.FORBIDDEN,
                            AccessErrorCode.EDGE_SITE_FORBIDDEN,
                            "Edge credential is not permitted for this site");
                }
                yield new Allow(ActorContext.anonymous());
            }
        };
    }

    private static Decision evaluateAnonymous(AccessAction action) {
        if (action == AccessAction.OPEN) {
            return new Allow(ActorContext.anonymous());
        }
        return new Deny(HttpStatus.UNAUTHORIZED, AccessErrorCode.UNAUTHENTICATED, UNAUTHENTICATED_MESSAGE);
    }

    private static Decision evaluateEdge(AccessAction action, ActorResolution.EdgeSite edge) {
        if (action == AccessAction.EDGE_CONFIG_READ) {
            return new Allow(ActorContext.anonymous());
        }
        if (isLogbookAction(action)) {
            return new Deny(HttpStatus.FORBIDDEN, AccessErrorCode.FORBIDDEN, FORBIDDEN_MESSAGE);
        }
        return new Deny(HttpStatus.FORBIDDEN, AccessErrorCode.FORBIDDEN, FORBIDDEN_MESSAGE);
    }

    private static boolean isLogbookAction(AccessAction action) {
        return action == AccessAction.LOGBOOK_READ
                || action == AccessAction.LOGBOOK_WRITE
                || action == AccessAction.LOGBOOK_ADMIN
                || action == AccessAction.LOGBOOK_CORRECTION_REQUEST
                || action == AccessAction.LOGBOOK_CORRECTION_APPROVE
                || action == AccessAction.RECIPE_READ
                || action == AccessAction.RECIPE_WRITE
                || action == AccessAction.RECIPE_APPROVE
                || action == AccessAction.BATCH_OPERATE
                || action == AccessAction.AUTOMATION_POLICY_WRITE
                || action == AccessAction.BATCH_AI_READ
                || action == AccessAction.BATCH_AI_OPERATE
                || action == AccessAction.BATCH_AI_ADMIN
                || action == AccessAction.HMI_READ
                || action == AccessAction.HMI_WRITE
                || action == AccessAction.HMI_PUBLISH
                || action == AccessAction.REPORT_READ
                || action == AccessAction.REPORT_ADMIN;
    }

    private static Decision evaluateActor(AccessAction action, ActorContext actor) {
        ActorRole role = actor.role();
        boolean allowed =
                switch (action) {
                    case OPEN -> true;
                    case AUTHENTICATED_READ -> role != null;
                    case REGISTRY_WRITE, ACTOR_ADMIN, ONBOARDING_PROBE, TELEMETRY_INGEST ->
                            role == ActorRole.ONBOARDING_ADMIN;
                    case COMMAND_WRITE -> role == ActorRole.OPERATOR || role == ActorRole.SUPERVISOR;
                    case CRITICAL_WRITE_APPROVE ->
                            role == ActorRole.SUPERVISOR || role == ActorRole.ONBOARDING_ADMIN;
                    case EDGE_CONFIG_READ -> false;
                    case LOGBOOK_READ -> role != null;
                    case LOGBOOK_WRITE, LOGBOOK_CORRECTION_REQUEST ->
                            role == ActorRole.OPERATOR || role == ActorRole.SUPERVISOR;
                    case LOGBOOK_ADMIN, LOGBOOK_CORRECTION_APPROVE ->
                            role == ActorRole.ONBOARDING_ADMIN;
                    case RECIPE_READ -> role != null;
                    case RECIPE_WRITE, AUTOMATION_POLICY_WRITE ->
                            role == ActorRole.SUPERVISOR || role == ActorRole.ONBOARDING_ADMIN;
                    case RECIPE_APPROVE -> role == ActorRole.ONBOARDING_ADMIN;
                    case BATCH_OPERATE ->
                            role == ActorRole.OPERATOR || role == ActorRole.SUPERVISOR;
                    case BATCH_AI_READ -> role != null;
                    case BATCH_AI_OPERATE ->
                            role == ActorRole.OPERATOR || role == ActorRole.SUPERVISOR;
                    case BATCH_AI_ADMIN -> role == ActorRole.ONBOARDING_ADMIN;
                    case HMI_READ -> role != null;
                    case HMI_WRITE ->
                            role == ActorRole.SUPERVISOR || role == ActorRole.ONBOARDING_ADMIN;
                    case HMI_PUBLISH -> role == ActorRole.ONBOARDING_ADMIN;
                    case REPORT_READ -> role != null;
                    case REPORT_ADMIN -> role == ActorRole.ONBOARDING_ADMIN;
                    case SHIFT_REPORT_READ -> role != null;
                    case SHIFT_REPORT_ADMIN -> role == ActorRole.ONBOARDING_ADMIN;
                };
        if (allowed) {
            return new Allow(actor);
        }
        return new Deny(HttpStatus.FORBIDDEN, AccessErrorCode.FORBIDDEN, FORBIDDEN_MESSAGE);
    }
}