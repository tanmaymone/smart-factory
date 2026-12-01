package com.factory.central.logbook.web;

import com.factory.central.logbook.service.FieldCredentialService;
import com.factory.central.logbook.web.dto.LogbookDtos.FieldCredentialSummaryResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.WebAuthnRegisterOptionsRequest;
import com.factory.central.logbook.web.dto.LogbookDtos.WebAuthnRegisterOptionsResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.WebAuthnRegisterVerifyRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/field/credentials")
public class LogbookFieldCredentialRegistrationController {

    private final FieldCredentialService fieldCredentialService;

    public LogbookFieldCredentialRegistrationController(FieldCredentialService fieldCredentialService) {
        this.fieldCredentialService = fieldCredentialService;
    }

    @PostMapping("/register/options")
    public WebAuthnRegisterOptionsResponse options(@Valid @RequestBody WebAuthnRegisterOptionsRequest request) {
        return fieldCredentialService.registerOptions(request.enrollmentToken());
    }

    @PostMapping("/register/verify")
    public ResponseEntity<FieldCredentialSummaryResponse> verify(
            @Valid @RequestBody WebAuthnRegisterVerifyRequest request) {
        FieldCredentialSummaryResponse body = fieldCredentialService.registerVerify(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }
}