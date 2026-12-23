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
        Optional<AccessAction> recipe = classifyRecipe(normalizedPath, normalizedMethod);
        if (recipe.isPresent()) {
            return Optional.of(new AccessRouteMatch(recipe.get(), Optional.empty()));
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
        final String approvePrefix = "/api/recipes/versions/";
        if ("POST".equals(method) && path.startsWith(approvePrefix) && path.endsWith("/approve")) {
            String middle = path.substring(approvePrefix.length(), path.length() - "/approve".length());
            if (!middle.isEmpty() && !middle.contains("/")) {
                return Optional.of(AccessAction.RECIPE_APPROVE);
            }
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