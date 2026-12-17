package com.factory.central.logbook.service;

import com.factory.central.access.AccessException;
import com.factory.central.access.AuthUserResponse;
import com.factory.central.access.biometric.service.BiometricFieldAuthService;
import com.factory.central.access.biometric.web.BiometricDtos;
import com.factory.central.logbook.auth.RoundStepUpTokenService;
import com.factory.central.logbook.support.AccessExceptionMapper;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthChallengeRequest;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthChallengeResponse;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthVerifyRequest;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthVerifyResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public class FieldAuthService {

    private final BiometricFieldAuthService biometricFieldAuthService;
    private final RoundStepUpTokenService stepUpTokenService;

    public FieldAuthService(
            BiometricFieldAuthService biometricFieldAuthService, RoundStepUpTokenService stepUpTokenService) {
        this.biometricFieldAuthService = biometricFieldAuthService;
        this.stepUpTokenService = stepUpTokenService;
    }

    public FieldAuthChallengeResponse challenge(FieldAuthChallengeRequest request) {
        try {
            Optional<String> actorId = Optional.ofNullable(request == null ? null : request.actorId())
                    .map(String::trim)
                    .filter(s -> !s.isEmpty());
            BiometricDtos.WebAuthnLoginChallengeResponse body = biometricFieldAuthService.challenge(actorId);
            return new FieldAuthChallengeResponse(
                    body.challengeId(),
                    body.challenge(),
                    body.rpId(),
                    body.timeout(),
                    body.userVerification(),
                    body.allowCredentials().stream()
                            .map(c -> new FieldAuthChallengeResponse.AllowCredentialDescriptor(
                                    c.type(), c.id(), c.transports()))
                            .toList(),
                    body.challengeExpiresAt());
        } catch (AccessException ex) {
            throw AccessExceptionMapper.toLogbook(ex);
        }
    }

    public FieldAuthVerifyResponse verify(
            FieldAuthVerifyRequest request, HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        try {
            BiometricDtos.WebAuthnLoginVerifyRequest verifyRequest = new BiometricDtos.WebAuthnLoginVerifyRequest(
                    request.challengeId(),
                    request.id(),
                    request.rawId(),
                    request.type(),
                    new BiometricDtos.WebAuthnLoginVerifyRequest.AssertionResponse(
                            request.response().clientDataJSON(),
                            request.response().authenticatorData(),
                            request.response().signature(),
                            request.response().userHandle()));
            AuthUserResponse session = biometricFieldAuthService.verify(verifyRequest, httpRequest, httpResponse);
            Instant stepUpExpires = stepUpTokenService.writeStepUpCookie(session.actorId(), httpRequest, httpResponse);
            return new FieldAuthVerifyResponse(
                    session.actorId(), session.displayName(), session.role(), stepUpExpires, null);
        } catch (AccessException ex) {
            throw AccessExceptionMapper.toLogbook(ex);
        }
    }
}