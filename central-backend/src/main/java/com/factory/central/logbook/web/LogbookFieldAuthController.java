package com.factory.central.logbook.web;

import com.factory.central.logbook.service.FieldAuthService;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthChallengeRequest;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthChallengeResponse;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthVerifyRequest;
import com.factory.central.logbook.web.dto.LogbookFieldAuthDtos.FieldAuthVerifyResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/field/auth")
public class LogbookFieldAuthController {

    private final FieldAuthService fieldAuthService;
    private final CookieCsrfTokenRepository csrfTokenRepository;

    public LogbookFieldAuthController(FieldAuthService fieldAuthService, CookieCsrfTokenRepository csrfTokenRepository) {
        this.fieldAuthService = fieldAuthService;
        this.csrfTokenRepository = csrfTokenRepository;
    }

    @PostMapping("/challenge")
    public FieldAuthChallengeResponse challenge(@RequestBody(required = false) FieldAuthChallengeRequest request) {
        return fieldAuthService.challenge(request);
    }

    @PostMapping("/verify")
    public FieldAuthVerifyResponse verify(
            @Valid @RequestBody FieldAuthVerifyRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        FieldAuthVerifyResponse response = fieldAuthService.verify(request, httpRequest, httpResponse);
        CsrfToken csrfToken = csrfTokenRepository.generateToken(httpRequest);
        csrfTokenRepository.saveToken(csrfToken, httpRequest, httpResponse);
        return new FieldAuthVerifyResponse(
                response.actorId(),
                response.displayName(),
                response.role(),
                response.stepUpExpiresAt(),
                csrfToken.getToken());
    }
}