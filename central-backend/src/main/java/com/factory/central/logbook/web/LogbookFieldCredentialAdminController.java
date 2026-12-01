package com.factory.central.logbook.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.logbook.service.FieldCredentialService;
import com.factory.central.logbook.web.dto.LogbookDtos.ActorFieldCredentialsResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.EnrollmentTokenCreatedResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.IssueEnrollmentTokenRequest;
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
@RequestMapping("/api/logbook/admin/actors")
public class LogbookFieldCredentialAdminController {

    private final FieldCredentialService fieldCredentialService;

    public LogbookFieldCredentialAdminController(FieldCredentialService fieldCredentialService) {
        this.fieldCredentialService = fieldCredentialService;
    }

    @PostMapping("/{id}/field-credentials/enrollment-token")
    public ResponseEntity<EnrollmentTokenCreatedResponse> issueToken(
            @PathVariable("id") String actorId,
            @RequestBody(required = false) IssueEnrollmentTokenRequest request) {
        EnrollmentTokenCreatedResponse body =
                fieldCredentialService.issueEnrollmentToken(ActorContextHolder.current(), actorId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @GetMapping("/{id}/field-credentials")
    public ActorFieldCredentialsResponse list(@PathVariable("id") String actorId) {
        return fieldCredentialService.listFieldCredentials(actorId);
    }

    @DeleteMapping("/{id}/field-credentials/{credentialId}")
    public ResponseEntity<Void> revoke(
            @PathVariable("id") String actorId, @PathVariable UUID credentialId) {
        fieldCredentialService.revokeCredential(actorId, credentialId);
        return ResponseEntity.noContent().build();
    }
}