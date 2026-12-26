package com.factory.central.access.biometric.web;

import com.factory.central.access.AuthUserResponse;
import com.factory.central.access.biometric.service.BiometricConsoleAuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/auth")
public class AuthBiometricLoginController {

    private final BiometricConsoleAuthService consoleAuthService;

    public AuthBiometricLoginController(BiometricConsoleAuthService consoleAuthService) {
        this.consoleAuthService = consoleAuthService;
    }

    @PostMapping("/login/methods")
    public BiometricDtos.LoginMethodsResponse loginMethods(@Valid @RequestBody BiometricDtos.LoginMethodsRequest request) {
        return consoleAuthService.loginMethods(request);
    }

    @PostMapping("/webauthn/challenge")
    public BiometricDtos.WebAuthnLoginChallengeResponse webauthnChallenge(
            @RequestBody(required = false) BiometricDtos.WebAuthnLoginChallengeRequest request) {
        return consoleAuthService.webauthnChallenge(request);
    }

    @PostMapping("/webauthn/verify")
    public AuthUserResponse webauthnVerify(
            @Valid @RequestBody BiometricDtos.WebAuthnLoginVerifyRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        return consoleAuthService.webauthnVerify(request, httpRequest, httpResponse);
    }

    @PostMapping("/face/challenge")
    public BiometricDtos.FaceChallengeResponse faceChallenge(@Valid @RequestBody BiometricDtos.FaceChallengeRequest request) {
        return consoleAuthService.faceChallenge(request);
    }

    @PostMapping(value = "/face/verify", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AuthUserResponse faceVerify(
            @RequestPart("challengeId") String challengeId,
            @RequestPart("image") MultipartFile image,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse)
            throws Exception {
        byte[] bytes = image.getBytes();
        String contentType = image.getContentType();
        return consoleAuthService.faceVerify(
                UUID.fromString(challengeId.trim()), bytes, contentType, httpRequest, httpResponse);
    }
}