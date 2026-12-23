package com.factory.central.access.biometric.service;

import com.factory.central.access.biometric.AccessIdGenerator;
import com.factory.central.access.biometric.BiometricCredentialAuditEvent;
import com.factory.central.access.biometric.persistence.BiometricCredentialAuditRepository;
import java.time.Clock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class BiometricCredentialAuditListener {

    private final BiometricCredentialAuditRepository auditRepository;
    private final AccessIdGenerator idGenerator;
    private final Clock clock;

    public BiometricCredentialAuditListener(
            BiometricCredentialAuditRepository auditRepository, AccessIdGenerator idGenerator, Clock clock) {
        this.auditRepository = auditRepository;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void onBiometricCredentialAudit(BiometricCredentialAuditEvent event) {
        auditRepository.insert(
                idGenerator.newId(),
                event.targetActorId(),
                event.performedByActorId(),
                event.action(),
                event.entityId(),
                event.message(),
                event.detail(),
                clock.instant());
    }
}