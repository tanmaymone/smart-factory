package com.factory.central.logbook.auth;

import org.springframework.stereotype.Component;

@Component
public class FieldFaceVerificationGateway {

    public void verifyIfConfigured(String actorId, byte[] faceCapture) {
        // M5.2: optional DeepInfra face verification deferred; no-op when disabled.
    }
}