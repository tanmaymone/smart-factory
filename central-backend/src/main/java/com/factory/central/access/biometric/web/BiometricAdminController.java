package com.factory.central.access.biometric.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.access.biometric.domain.EnrollmentPurpose;
import com.factory.central.access.biometric.domain.EnrollmentTarget;
import com.factory.central.access.biometric.service.BiometricCredentialService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/access/actors/{actorId}/biometric")
public class BiometricAdminController {

    private final BiometricCredentialService credentialService;

    public BiometricAdminController(BiometricCredentialService credentialService) {
        this.credentialService = credentialService;
    }

    @PostMapping("/enrollment-tokens")
    public ResponseEntity<BiometricDtos.EnrollmentTokenCreatedResponse> issueToken(
            @PathVariable String actorId, @Valid @RequestBody(required = false) BiometricDtos.IssueEnrollmentTokenRequest request) {
        String adminId = ActorContextHolder.current().actorId();
        String purpose = request == null || request.purpose() == null ? EnrollmentPurpose.WEBAUTHN.name() : request.purpose();
        String target = request == null || request.target() == null ? EnrollmentTarget.CONSOLE.name() : request.target();
        Long ttl = request == null ? null : request.ttlSeconds();
        var body = credentialService.issueEnrollmentToken(adminId, actorId, purpose, target, ttl);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @GetMapping("/enrollment-tokens")
    public List<BiometricDtos.EnrollmentTokenSummary> listTokens(@PathVariable String actorId) {
        return credentialService.listActiveTokens(actorId);
    }

    @DeleteMapping("/enrollment-tokens/{tokenId}")
    public ResponseEntity<Void> revokeToken(@PathVariable String actorId, @PathVariable UUID tokenId) {
        credentialService.revokeToken(actorId, tokenId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/credentials")
    public BiometricDtos.BiometricCredentialListResponse listCredentials(@PathVariable String actorId) {
        return credentialService.listCredentials(actorId);
    }

    @DeleteMapping("/credentials/{credentialId}")
    public ResponseEntity<Void> revokeCredential(@PathVariable String actorId, @PathVariable UUID credentialId) {
        credentialService.revokeCredential(actorId, credentialId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/face")
    public ResponseEntity<Void> revokeFace(@PathVariable String actorId) {
        credentialService.revokeFace(actorId);
        return ResponseEntity.noContent().build();
    }
}