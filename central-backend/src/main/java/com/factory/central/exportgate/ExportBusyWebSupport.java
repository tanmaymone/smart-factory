package com.factory.central.exportgate;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.servlet.HandlerMapping;

public final class ExportBusyWebSupport {

    private ExportBusyWebSupport() {}

    public static void clearProducibleMediaTypes(HttpServletRequest request) {
        if (request != null) {
            request.removeAttribute(HandlerMapping.PRODUCIBLE_MEDIA_TYPES_ATTRIBUTE);
        }
    }
}