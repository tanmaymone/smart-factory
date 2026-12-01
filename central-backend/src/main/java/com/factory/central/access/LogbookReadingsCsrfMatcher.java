package com.factory.central.access;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;

public final class LogbookReadingsCsrfMatcher implements RequestMatcher {

    private final AuthProperties authProperties;

    public LogbookReadingsCsrfMatcher(AuthProperties authProperties) {
        this.authProperties = authProperties;
    }

    @Override
    public boolean matches(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String path = resolvePath(request);
        if (!"/api/logbook/readings".equals(path)) {
            return false;
        }
        return readCookie(request, authProperties.getSessionCookieName()) != null;
    }

    private static String resolvePath(HttpServletRequest request) {
        if (!org.springframework.web.util.ServletRequestPathUtils.hasParsedRequestPath(request)) {
            org.springframework.web.util.ServletRequestPathUtils.parseAndCache(request);
        }
        return AccessRoute.normalize(
                org.springframework.web.util.ServletRequestPathUtils.getParsedRequestPath(request)
                        .pathWithinApplication()
                        .value());
    }

    private static String readCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }
}