package com.factory.central.hmi.persistence;

import com.factory.central.hmi.domain.HmiVersionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record HmiVersionRow(
        UUID id,
        UUID screenId,
        int versionNumber,
        HmiVersionStatus status,
        int revision,
        int canvasWidth,
        int canvasHeight,
        String backgroundObjectKey,
        String backgroundContentType,
        String elementsJson,
        List<String> referencedTagCodes,
        String configHash,
        String ownerActorId,
        String createdBy,
        Instant createdAt,
        String publishedBy,
        Instant publishedAt) {}