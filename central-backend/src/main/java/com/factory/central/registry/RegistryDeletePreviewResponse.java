package com.factory.central.registry;

import java.util.List;

public record RegistryDeletePreviewResponse(
        String siteCode,
        String lineCode,
        RegistryLifecycle lifecycle,
        int lineCount,
        int tagCount,
        int activeEdgeTokenCount,
        boolean edgeOnline,
        long logbookReadingCount,
        long hmiScreenCount,
        List<String> blockers) {}