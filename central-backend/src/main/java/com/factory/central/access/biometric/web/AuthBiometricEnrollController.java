package com.factory.central.access.biometric.web;

import com.factory.central.access.biometric.service.BiometricConsoleAuthService;
import com.factory.central.access.biometric.service.BiometricCredentialService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/auth/enroll")
public class AuthBiometricEnrollController {

    private final BiometricConsoleAuthService consoleAuthService;
    private final BiometricCredentialService credentialService;

    public AuthBiometricEnrollController(
            BiometricConsoleAuthService consoleAuthService, BiometricCredentialService credentialService) {
        this.consoleAuthService = consoleAuthService;
        this.credentialService = credentialService;
    }

    @PostMapping("/inspect")
    public BiometricDtos.EnrollInspectResponse inspect(@Valid @RequestBody BiometricDtos.EnrollInspectRequest request) {
        return consoleAuthService.enrollInspect(request);
    }

    @PostMapping("/webauthn/options")
    public BiometricDtos.WebAuthnRegisterOptionsResponse webauthnOptions(
            @Valid @RequestBody BiometricDtos.EnrollWebAuthnOptionsRequest request) {
        return credentialService.registerOptions(request.enrollmentToken());
    }

    @PostMapping("/webauthn/verify")
    public BiometricDtos.WebAuthnCredentialSummary webauthnVerify(
            @Valid @RequestBody BiometricDtos.EnrollWebAuthnVerifyRequest request) {
        return credentialService.registerVerify(request);
    }

    @PostMapping(value = "/face", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BiometricDtos.FaceEnrollResponse enrollFace(
            @RequestPart("enrollmentToken") String enrollmentToken, @RequestPart("image") MultipartFile image)
            throws Exception {
        return credentialService.enrollFace(enrollmentToken, image.getBytes(), image.getContentType());
    }
}