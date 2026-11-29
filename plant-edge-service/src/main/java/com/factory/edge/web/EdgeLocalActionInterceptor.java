package com.factory.edge.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Mutating edge-local security routes require {@code X-Edge-Local-Action: 1}. */
@Component
public class EdgeLocalActionInterceptor implements HandlerInterceptor {

    static final String HEADER = "X-Edge-Local-Action";
    static final String HEADER_VALUE = "1";
    static final String CSRF_CODE = "CSRF_HEADER_REQUIRED";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if (!requiresCsrfHeader(request)) {
            return true;
        }
        String value = request.getHeader(HEADER);
        if (HEADER_VALUE.equals(value)) {
            return true;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter()
                .write(
                        "{\"code\":\""
                                + CSRF_CODE
                                + "\",\"message\":\"Missing or invalid "
                                + HEADER
                                + " header\"}");
        return false;
    }

    private static boolean requiresCsrfHeader(HttpServletRequest request) {
        String method = request.getMethod();
        if (!("POST".equalsIgnoreCase(method) || "DELETE".equalsIgnoreCase(method))) {
            return false;
        }
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        if (uri.startsWith("/api/edge/security/")) {
            return true;
        }
        return "/api/edge/opcua/reconnect".equals(uri);
    }
}