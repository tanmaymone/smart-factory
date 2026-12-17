package com.factory.central.access.biometric.service;

import com.factory.central.access.biometric.BiometricCredentialAuditEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
public class BiometricCredentialAuditPublisher {

    private final ApplicationEventPublisher eventPublisher;

    public BiometricCredentialAuditPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    public void publish(BiometricCredentialAuditEvent event) {
        eventPublisher.publishEvent(event);
    }
}