package com.factory.central.access.biometric.service;

import com.factory.central.access.AccessErrorCode;
import com.factory.central.access.AccessException;
import com.factory.central.access.ActorEntity;
import com.factory.central.access.ActorRepository;
import com.factory.central.access.ActorRole;
import com.factory.central.access.AuthProperties;
import com.factory.central.access.biometric.persistence.ActorFaceReferenceRepository;
import com.factory.central.access.biometric.persistence.ActorWebAuthnCredentialRepository;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BiometricLoginPolicy {

    private final ActorRepository actorRepository;
    private final ActorWebAuthnCredentialRepository credentialRepository;
    private final ActorFaceReferenceRepository faceReferenceRepository;
    private final AuthProperties authProperties;

    public BiometricLoginPolicy(
            ActorRepository actorRepository,
            ActorWebAuthnCredentialRepository credentialRepository,
            ActorFaceReferenceRepository faceReferenceRepository,
            AuthProperties authProperties) {
        this.actorRepository = actorRepository;
        this.credentialRepository = credentialRepository;
        this.faceReferenceRepository = faceReferenceRepository;
        this.authProperties = authProperties;
    }

    public boolean faceEnabled() {
        return !authProperties.getFace().getVerifyUrl().isBlank();
    }

    @Transactional(readOnly = true)
    public boolean hasUsableBiometric(String actorId) {
        return hasWebAuthn(actorId) || (faceEnabled() && faceReferenceRepository.existsById(actorId));
    }

    @Transactional(readOnly = true)
    public void assertPasswordAllowed(String actorId) {
        ActorEntity actor = actorRepository
                .findById(actorId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.INVALID_CREDENTIALS,
                        "Invalid username or password",
                        HttpStatus.UNAUTHORIZED));
        if (!actor.isEnabled()) {
            throw new AccessException(
                    AccessErrorCode.ACCOUNT_DISABLED, "Account is disabled", HttpStatus.FORBIDDEN);
        }
        if (actor.isBootstrap() || actor.getRole() == ActorRole.VIEWER) {
            return;
        }
        if (hasUsableBiometric(actorId)) {
            throw new AccessException(
                    AccessErrorCode.PASSWORD_LOGIN_DISABLED,
                    "Password login is disabled for this account",
                    HttpStatus.FORBIDDEN);
        }
    }

    @Transactional(readOnly = true)
    public List<String> loginMethods(String actorId) {
        ActorEntity actor = actorRepository
                .findById(actorId)
                .orElseThrow(() -> new AccessException(
                        AccessErrorCode.INVALID_CREDENTIALS,
                        "Invalid username or password",
                        HttpStatus.UNAUTHORIZED));
        if (!actor.isEnabled()) {
            throw new AccessException(
                    AccessErrorCode.ACCOUNT_DISABLED, "Account is disabled", HttpStatus.FORBIDDEN);
        }
        List<String> methods = new ArrayList<>();
        if (actor.isBootstrap() || actor.getRole() == ActorRole.VIEWER || !hasUsableBiometric(actorId)) {
            methods.add("PASSWORD");
        }
        if (hasWebAuthn(actorId)) {
            methods.add("WEBAUTHN");
        }
        if (faceEnabled() && faceReferenceRepository.existsById(actorId)) {
            methods.add("FACE");
        }
        return List.copyOf(methods);
    }

    private boolean hasWebAuthn(String actorId) {
        return !credentialRepository.findByActorIdOrderByCreatedAtDesc(actorId).isEmpty();
    }
}