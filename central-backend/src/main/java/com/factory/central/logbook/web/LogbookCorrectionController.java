package com.factory.central.logbook.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.logbook.service.LogbookCorrectionService;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CreateCorrectionRequest;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CreateCorrectionRequestResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/correction-requests")
public class LogbookCorrectionController {

    private final LogbookCorrectionService correctionService;

    public LogbookCorrectionController(LogbookCorrectionService correctionService) {
        this.correctionService = correctionService;
    }

    @PostMapping
    public ResponseEntity<CreateCorrectionRequestResponse> create(@Valid @RequestBody CreateCorrectionRequest request) {
        CreateCorrectionRequestResponse body =
                correctionService.createRequest(ActorContextHolder.current(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }
}