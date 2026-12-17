package com.factory.central.access.biometric;

import java.util.Map;

public record BiometricCredentialAuditEvent(
        String targetActorId,
        String performedByActorId,
        String action,
        String entityId,
        String message,
        Map<String, Object> detail) {}