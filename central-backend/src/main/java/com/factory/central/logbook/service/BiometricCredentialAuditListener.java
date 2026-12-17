package com.factory.central.logbook.service;

import com.factory.central.access.biometric.BiometricCredentialAuditEvent;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class BiometricCredentialAuditListener {

    private final LogbookAuditService auditService;

    public BiometricCredentialAuditListener(LogbookAuditService auditService) {
        this.auditService = auditService;
    }

    @EventListener
    @Transactional
    public void onBiometricCredentialAudit(BiometricCredentialAuditEvent event) {
        Map<String, Object> detail = event.detail() == null ? Map.of() : event.detail();
        auditService.record(
                "field_credential",
                event.action(),
                null,
                null,
                event.entityId(),
                event.performedByActorId(),
                event.message(),
                detail);
    }
}