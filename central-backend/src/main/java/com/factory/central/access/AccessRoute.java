package com.factory.central.access;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.RequestPath;
import org.springframework.web.util.ServletRequestPathUtils;

public final class AccessRoute {

    private AccessRoute() {}

    public static Optional<AccessRouteMatch> match(HttpServletRequest request) {
        String method = request.getMethod() == null ? "" : request.getMethod().toUpperCase();
        String path = normalize(pathWithinApplication(request));
        return match(method, path);
    }

    public static Optional<AccessAction> classify(HttpServletRequest request) {
        return match(request).map(AccessRouteMatch::action);
    }

    public static Optional<AccessAction> classify(String method, String path) {
        return match(method, path).map(AccessRouteMatch::action);
    }

    public static Optional<AccessRouteMatch> match(String method, String path) {
        String normalizedMethod = method == null ? "" : method.toUpperCase();
        String normalizedPath = normalize(path);

        if (isAuthOpenRoute(normalizedPath, normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.OPEN, Optional.empty()));
        }
        if ("/api/auth/logout".equals(normalizedPath) && "POST".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.OPEN, Optional.empty()));
        }
        if ("/api/auth/me".equals(normalizedPath) && "GET".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
        }

        Optional<String> edgeSiteId = extractEdgeConfigSiteId(normalizedPath);
        if (edgeSiteId.isPresent()
                && ("GET".equals(normalizedMethod) || "HEAD".equals(normalizedMethod))) {
            return Optional.of(new AccessRouteMatch(AccessAction.EDGE_CONFIG_READ, edgeSiteId));
        }

        if (isRegistry(normalizedPath)) {
            if ("GET".equals(normalizedMethod) || "HEAD".equals(normalizedMethod)) {
                return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
            }
            return Optional.of(new AccessRouteMatch(AccessAction.REGISTRY_WRITE, Optional.empty()));
        }
        if ("/api/commands/audit".equals(normalizedPath) && "GET".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
        }
        if (isCommandApprovalsList(normalizedPath) && "GET".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
        }
        if (isCommandApprovalDetail(normalizedPath) && "GET".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
        }
        if (isCommandApprovalAction(normalizedPath) && "POST".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.CRITICAL_WRITE_APPROVE, Optional.empty()));
        }
        if (isCommandsRoot(normalizedPath) && "POST".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.COMMAND_WRITE, Optional.empty()));
        }
        if (isAccess(normalizedPath)) {
            return Optional.of(new AccessRouteMatch(AccessAction.ACTOR_ADMIN, Optional.empty()));
        }
        if ("/api/onboarding/probe".equals(normalizedPath) && "POST".equals(normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.ONBOARDING_PROBE, Optional.empty()));
        }
        if (isOnboardingTemplates(normalizedPath)
                && ("GET".equals(normalizedMethod) || "HEAD".equals(normalizedMethod))) {
            return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
        }
        if ("/api/onboarding/checklist".equals(normalizedPath)
                && ("GET".equals(normalizedMethod) || "HEAD".equals(normalizedMethod))) {
            return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
        }
        if (startsWith(normalizedPath, "/api/telemetry")) {
            if ("/api/telemetry/ingest".equals(normalizedPath) && "POST".equals(normalizedMethod)) {
                return Optional.of(new AccessRouteMatch(AccessAction.TELEMETRY_INGEST, Optional.empty()));
            }
            if ("GET".equals(normalizedMethod) || "HEAD".equals(normalizedMethod)) {
                return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
            }
        }
        if (startsWith(normalizedPath, "/api/stream")
                && ("GET".equals(normalizedMethod) || "HEAD".equals(normalizedMethod))) {
            return Optional.of(new AccessRouteMatch(AccessAction.AUTHENTICATED_READ, Optional.empty()));
        }
        if (isActuatorRead(normalizedPath, normalizedMethod)) {
            return Optional.of(new AccessRouteMatch(AccessAction.OPEN, Optional.empty()));
        }
        Optional<AccessAction> shiftReport = classifyShiftReport(normalizedPath, normalizedMethod);
        if (shiftReport.isPresent()) {
            return Optional.of(new AccessRouteMatch(shiftReport.get(), Optional.empty()));
        }
        Optional<AccessAction> batchAi = classifyBatchAi(normalizedPath, normalizedMethod);
        if (batchAi.isPresent()) {
            return Optional.of(new AccessRouteMatch(batchAi.get(), Optional.empty()));
        }
        Optional<AccessAction> logbook = classifyLogbook(normalizedPath, normalizedMethod);
        if (logbook.isPresent()) {
            return Optional.of(new AccessRouteMatch(logbook.get(), Optional.empty()));
        }
        Optional<AccessAction> recipe = classifyRecipe(normalizedPath, normalizedMethod);
        if (recipe.isPresent()) {
            return Optional.of(new AccessRouteMatch(recipe.get(), Optional.empty()));
        }
        Optional<AccessAction> batch = classifyBatch(normalizedPath, normalizedMethod);
        if (batch.isPresent()) {
            return Optional.of(new AccessRouteMatch(batch.get(), Optional.empty()));
        }
        Optional<AccessAction> hmi = classifyHmi(normalizedPath, normalizedMethod);
        if (hmi.isPresent()) {
            return Optional.of(new AccessRouteMatch(hmi.get(), Optional.empty()));
        }
        Optional<AccessAction> report = classifyReport(normalizedPath, normalizedMethod);
        if (report.isPresent()) {
            return Optional.of(new AccessRouteMatch(report.get(), Optional.empty()));
        }
        return Optional.empty();
    }

    static Optional<AccessAction> classifyReport(String path, String method) {
        if (!startsWith(path, "/api/report") && !"/api/report".equals(path)) {
            return Optional.empty();
        }
        if (path.startsWith("/api/report/area-reports/") && ("POST".equals(method))) {
            return Optional.of(AccessAction.REPORT_READ);
        }
        if (("GET".equals(method) || "HEAD".equals(method))
                && (path.equals("/api/report/branding") || path.matches("/api/report/branding/[^/]+/logo")
                        || path.equals("/api/report/areas")
                        || path.startsWith("/api/report/formats"))) {
            return Optional.of(AccessAction.REPORT_READ);
        }
        if ("GET".equals(method) && path.startsWith("/api/report/branding/")) {
            return Optional.of(AccessAction.REPORT_READ);
        }
        return Optional.of(AccessAction.REPORT_ADMIN);
    }

    static Optional<AccessAction> classifyHmi(String path, String method) {
        if (!startsWith(path, "/api/hmi") && !"/api/hmi".equals(path)) {
            return Optional.empty();
        }
        final String versionsPrefix = "/api/hmi/screens/";
        if ("POST".equals(method) && path.startsWith(versionsPrefix)) {
            String publishSuffix = null;
            if (path.endsWith("/publish")) {
                publishSuffix = "/publish";
            } else if (path.endsWith("/republish")) {
                publishSuffix = "/republish";
            }
            if (publishSuffix != null) {
                String middle = path.substring(versionsPrefix.length(), path.length() - publishSuffix.length());
                int slash = middle.indexOf('/');
                if (slash > 0 && middle.substring(slash).startsWith("/versions/")) {
                    String afterVersions = middle.substring(slash + "/versions/".length());
                    if (!afterVersions.isEmpty() && !afterVersions.contains("/")) {
                        return Optional.of(AccessAction.HMI_PUBLISH);
                    }
                }
            }
        }
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return Optional.of(AccessAction.HMI_READ);
        }
        return Optional.of(AccessAction.HMI_WRITE);
    }

    static Optional<AccessAction> classifyRecipe(String path, String method) {
        if (!startsWith(path, "/api/recipes") && !"/api/recipes".equals(path)) {
            return Optional.empty();
        }
        final String automationPrefix = "/api/recipes/automation-policy/";
        if (path.startsWith(automationPrefix) && "PUT".equals(method)) {
            return Optional.of(AccessAction.AUTOMATION_POLICY_WRITE);
        }
        final String approvePrefix = "/api/recipes/versions/";
        if ("POST".equals(method) && path.startsWith(approvePrefix) && path.endsWith("/backtest")) {
            String middle = path.substring(approvePrefix.length(), path.length() - "/backtest".length());
            if (!middle.isEmpty() && !middle.contains("/")) {
                return Optional.of(AccessAction.RECIPE_WRITE);
            }
        }
        if ("POST".equals(method) && path.startsWith(approvePrefix) && path.endsWith("/approve")) {
            String middle = path.substring(approvePrefix.length(), path.length() - "/approve".length());
            if (!middle.isEmpty() && !middle.contains("/")) {
                return Optional.of(AccessAction.RECIPE_APPROVE);
            }
        }
        if ("POST".equals(method) && "/api/recipes/demo/seed".equals(path)) {
            return Optional.of(AccessAction.RECIPE_APPROVE);
        }
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return Optional.of(AccessAction.RECIPE_READ);
        }
        return Optional.of(AccessAction.RECIPE_WRITE);
    }

    static Optional<AccessAction> classifyShiftReport(String path, String method) {
        if (!startsWith(path, "/api/shift-reports") && !"/api/shift-reports".equals(path)) {
            return Optional.empty();
        }
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return Optional.of(AccessAction.SHIFT_REPORT_READ);
        }
        return Optional.of(AccessAction.SHIFT_REPORT_ADMIN);
    }

    static Optional<AccessAction> classifyBatchAi(String path, String method) {
        if (!startsWith(path, "/api/batch-ai") && !"/api/batch-ai".equals(path)) {
            return Optional.empty();
        }
        if ("POST".equals(method)) {
            if (path.matches("^/api/batch-ai/batches/[^/]+/phase-summaries/extract$")) {
                return Optional.of(AccessAction.BATCH_AI_ADMIN);
            }
            if (path.matches("^/api/batch-ai/batches/[^/]+/suggestions$")) {
                return Optional.of(AccessAction.BATCH_AI_OPERATE);
            }
            if (path.matches("^/api/batch-ai/suggestions/[^/]+/dismiss$")) {
                return Optional.of(AccessAction.BATCH_AI_OPERATE);
            }
            if ("/api/batch-ai/golden-profiles".equals(path)) {
                return Optional.of(AccessAction.BATCH_AI_ADMIN);
            }
            if (path.matches("^/api/batch-ai/golden-profiles/[^/]+/activate$")
                    || path.matches("^/api/batch-ai/golden-profiles/[^/]+/deactivate$")) {
                return Optional.of(AccessAction.BATCH_AI_ADMIN);
            }
        }
        return Optional.of(AccessAction.BATCH_AI_READ);
    }

    static Optional<AccessAction> classifyBatch(String path, String method) {
        if (!startsWith(path, "/api/batches") && !"/api/batches".equals(path)) {
            return Optional.empty();
        }
        if (isBatchRuleExecutionRead(path, method) || isBatchProposalRead(path, method) || isBatchAutomationRead(path, method)) {
            return Optional.of(AccessAction.RECIPE_READ);
        }
        if ("GET".equals(method) || "HEAD".equals(method)) {
            return Optional.of(AccessAction.RECIPE_READ);
        }
        return Optional.of(AccessAction.BATCH_OPERATE);
    }

    private static boolean isBatchAutomationRead(String path, String method) {
        return ("GET".equals(method) || "HEAD".equals(method))
                && (path.endsWith("/automation") || path.endsWith("/automation-readiness"));
    }

    private static boolean isBatchProposalRead(String path, String method) {
        return ("GET".equals(method) || "HEAD".equals(method)) && path.contains("/proposals");
    }

    private static boolean isBatchRuleExecutionRead(String path, String method) {
        return ("GET".equals(method) || "HEAD".equals(method)) && path.endsWith("/rule-executions");
    }

    static Optional<AccessAction> classifyLogbook(String path, String method) {
        if ("POST".equals(method)) {
            if ("/api/logbook/field/auth/challenge".equals(path)
                    || "/api/logbook/field/auth/verify".equals(path)
                    || "/api/logbook/field/credentials/register/options".equals(path)
                    || "/api/logbook/field/credentials/register/verify".equals(path)) {
                return Optional.of(AccessAction.OPEN);
            }
            if ("/api/logbook/readings".equals(path)) {
                return Optional.of(AccessAction.LOGBOOK_WRITE);
            }
            if ("/api/logbook/correction-requests".equals(path)) {
                return Optional.of(AccessAction.LOGBOOK_CORRECTION_REQUEST);
            }
        }
        Optional<AccessAction> evidence = classifyReadingEvidence(path, method);
        if (evidence.isPresent()) {
            return evidence;
        }
        if ("/api/logbook/readings/history".equals(path) && ("GET".equals(method) || "HEAD".equals(method))) {
            return Optional.of(AccessAction.LOGBOOK_READ);
        }
        if ("/api/logbook/readings/series".equals(path) && ("GET".equals(method) || "HEAD".equals(method))) {
            return Optional.of(AccessAction.LOGBOOK_READ);
        }
        if ("/api/logbook/monitor".equals(path) && ("GET".equals(method) || "HEAD".equals(method))) {
            return Optional.of(AccessAction.LOGBOOK_READ);
        }
        if (startsWith(path, "/api/logbook/monitor/")
                && ("GET".equals(method) || "HEAD".equals(method))) {
            return Optional.of(AccessAction.LOGBOOK_READ);
        }
        if ("/api/logbook/shift-timeline".equals(path) && ("GET".equals(method) || "HEAD".equals(method))) {
            return Optional.of(AccessAction.LOGBOOK_READ);
        }
        Optional<AccessAction> byQr = classifyEquipmentByQr(path, method);
        if (byQr.isPresent()) {
            return byQr;
        }
        Optional<AccessAction> adminCorrection = classifyAdminCorrectionRequests(path, method);
        if (adminCorrection.isPresent()) {
            return adminCorrection;
        }
        if ("/api/logbook/admin".equals(path) || startsWith(path, "/api/logbook/admin/")) {
            return Optional.of(AccessAction.LOGBOOK_ADMIN);
        }
        return Optional.empty();
    }

    static Optional<AccessAction> classifyAdminCorrectionRequests(String path, String method) {
        final String prefix = "/api/logbook/admin/correction-requests";
        if ("/api/logbook/admin/correction-requests".equals(path)
                && ("GET".equals(method) || "HEAD".equals(method))) {
            return Optional.of(AccessAction.LOGBOOK_CORRECTION_APPROVE);
        }
        if (!path.startsWith(prefix + "/")) {
            return Optional.empty();
        }
        String rest = path.substring((prefix + "/").length());
        if ("POST".equals(method) && rest.endsWith("/approve")) {
            String middle = rest.substring(0, rest.length() - "/approve".length());
            if (!middle.isEmpty() && !middle.contains("/")) {
                return Optional.of(AccessAction.LOGBOOK_CORRECTION_APPROVE);
            }
        }
        if ("POST".equals(method) && rest.endsWith("/reject")) {
            String middle = rest.substring(0, rest.length() - "/reject".length());
            if (!middle.isEmpty() && !middle.contains("/")) {
                return Optional.of(AccessAction.LOGBOOK_CORRECTION_APPROVE);
            }
        }
        return Optional.empty();
    }

    static Optional<AccessAction> classifyReadingEvidence(String path, String method) {
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return Optional.empty();
        }
        final String prefix = "/api/logbook/readings/";
        final String suffix = "/evidence";
        if (!path.startsWith(prefix) || !path.endsWith(suffix)) {
            return Optional.empty();
        }
        String middle = path.substring(prefix.length(), path.length() - suffix.length());
        if (middle.isEmpty() || middle.contains("/")) {
            return Optional.empty();
        }
        return Optional.of(AccessAction.LOGBOOK_READ);
    }

    static Optional<AccessAction> classifyEquipmentByQr(String path, String method) {
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return Optional.empty();
        }
        final String prefix = "/api/logbook/equipment/by-qr/";
        if (!path.startsWith(prefix)) {
            return Optional.empty();
        }
        String token = path.substring(prefix.length());
        if (token.isEmpty() || token.contains("/")) {
            return Optional.empty();
        }
        return Optional.of(AccessAction.LOGBOOK_READ);
    }

    static Optional<String> extractEdgeConfigSiteId(String normalizedPath) {
        if (!startsWith(normalizedPath, "/api/edge/")) {
            return Optional.empty();
        }
        PathContainer parsed = PathContainer.parsePath(normalizedPath);
        List<String> segments = new ArrayList<>();
        for (PathContainer.Element element : parsed.elements()) {
            if (element instanceof PathContainer.PathSegment segment) {
                segments.add(segment.valueToMatch());
            }
        }
        if (segments.size() != 4) {
            return Optional.empty();
        }
        if (!"api".equals(segments.get(0))
                || !"edge".equals(segments.get(1))
                || !"config".equals(segments.get(3))) {
            return Optional.empty();
        }
        String siteId = segments.get(2);
        return siteId.isBlank() ? Optional.empty() : Optional.of(siteId);
    }

    static boolean isAuthOpenRoute(String path, String method) {
        if (!"POST".equals(method)) {
            return false;
        }
        if ("/api/auth/login".equals(path) || "/api/auth/login/methods".equals(path)) {
            return true;
        }
        if (path.startsWith("/api/auth/webauthn/") || path.startsWith("/api/auth/face/")) {
            return true;
        }
        return path.startsWith("/api/auth/enroll/");
    }

    static String normalize(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        StringBuilder collapsed = new StringBuilder(path.length());
        boolean previousSlash = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '/') {
                if (!previousSlash) {
                    collapsed.append(c);
                }
                previousSlash = true;
            } else {
                collapsed.append(c);
                previousSlash = false;
            }
        }
        String value = collapsed.toString();
        if (value.length() > 1 && value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value.isEmpty() ? "/" : value;
    }

    private static String pathWithinApplication(HttpServletRequest request) {
        if (!ServletRequestPathUtils.hasParsedRequestPath(request)) {
            ServletRequestPathUtils.parseAndCache(request);
        }
        RequestPath requestPath = ServletRequestPathUtils.getParsedRequestPath(request);
        return requestPath.pathWithinApplication().value();
    }

    private static boolean isRegistry(String path) {
        return "/api/registry".equals(path) || startsWith(path, "/api/registry/");
    }

    private static boolean isAccess(String path) {
        return "/api/access".equals(path) || startsWith(path, "/api/access/");
    }

    private static boolean isCommandsRoot(String path) {
        return "/api/commands".equals(path);
    }

    private static boolean isCommandApprovalsList(String path) {
        return "/api/commands/approvals".equals(path);
    }

    private static boolean isCommandApprovalDetail(String path) {
        return path != null
                && path.startsWith("/api/commands/approvals/")
                && path.substring("/api/commands/approvals/".length()).matches("[0-9a-fA-F\\-]{36}");
    }

    private static boolean isCommandApprovalAction(String path) {
        return path != null
                && path.startsWith("/api/commands/approvals/")
                && (path.endsWith("/approve") || path.endsWith("/reject"));
    }

    private static boolean isOnboardingTemplates(String path) {
        if ("/api/onboarding/templates".equals(path)) {
            return true;
        }
        if (!startsWith(path, "/api/onboarding/templates/")) {
            return false;
        }
        String rest = path.substring("/api/onboarding/templates/".length());
        return rest.indexOf('/') < 0 && !rest.isEmpty();
    }

    private static boolean startsWith(String path, String prefix) {
        return path.startsWith(prefix);
    }

    private static boolean isActuatorRead(String path, String method) {
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            return false;
        }
        return "/actuator/health".equals(path)
                || startsWith(path, "/actuator/health/")
                || "/actuator/info".equals(path)
                || "/actuator/prometheus".equals(path);
    }
}