package com.factory.central.logbook.web;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorContextHolder;
import com.factory.central.logbook.auth.RoundStepUpTokenService;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.service.LogbookReadingService;
import com.factory.central.logbook.storage.LogbookObjectStorage.StoredObject;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingHistoryPageResponse;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesResponse;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsRequest;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/logbook/readings")
public class LogbookReadingController {

    private final LogbookReadingService readingService;
    private final RoundStepUpTokenService stepUpTokenService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    public LogbookReadingController(
            LogbookReadingService readingService,
            RoundStepUpTokenService stepUpTokenService,
            ObjectMapper objectMapper,
            Validator validator) {
        this.readingService = readingService;
        this.stepUpTokenService = stepUpTokenService;
        this.objectMapper = objectMapper;
        this.validator = validator;
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<SubmitRoundReadingsResponse> submitJson(
            @Valid @RequestBody SubmitRoundReadingsRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) {
        ActorContext actor = requireActor(httpRequest);
        stepUpTokenService.requireValidStepUp(actor.actorId(), httpRequest);
        SubmitRoundReadingsResponse body = readingService.submit(actor, request, idempotencyKey, null);
        HttpStatus status = body.insertedCount() > 0 ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(body);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SubmitRoundReadingsResponse> submitMultipart(
            @RequestPart("payload") String payloadJson,
            @RequestPart(value = "evidence", required = false) MultipartFile evidence,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpRequest) throws Exception {
        ActorContext actor = requireActor(httpRequest);
        stepUpTokenService.requireValidStepUp(actor.actorId(), httpRequest);
        SubmitRoundReadingsRequest request;
        try {
            request = objectMapper.readValue(payloadJson, SubmitRoundReadingsRequest.class);
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Malformed or unreadable request body", HttpStatus.BAD_REQUEST);
        }
        validateSubmitRequest(request);
        SubmitRoundReadingsResponse body = readingService.submit(actor, request, idempotencyKey, evidence);
        HttpStatus status = body.insertedCount() > 0 ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(body);
    }

    @GetMapping("/history")
    public ReadingHistoryPageResponse history(
            @RequestParam UUID qrToken,
            @RequestParam(required = false) UUID parameterId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        int normalizedSize = Math.min(Math.max(size, 1), 200);
        int normalizedPage = Math.max(page, 0);
        if (from != null && to != null && from.isAfter(to)) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "Invalid value for parameter 'from'",
                    HttpStatus.BAD_REQUEST);
        }
        return readingService.history(qrToken, parameterId, from, to, normalizedPage, normalizedSize);
    }

    @GetMapping("/{id}/evidence")
    public ResponseEntity<Resource> evidenceGet(@PathVariable UUID id) {
        StoredObject stored = readingService.openEvidence(id);
        return evidenceResponse(stored);
    }

    @RequestMapping(value = "/{id}/evidence", method = RequestMethod.HEAD)
    public ResponseEntity<Void> evidenceHead(@PathVariable UUID id) {
        var meta = readingService.statEvidence(id);
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600, no-transform")
                .header("X-Content-Type-Options", "nosniff")
                .contentLength(meta.contentLength() >= 0 ? meta.contentLength() : 0)
                .build();
    }

    @GetMapping("/series")
    public ReadingSeriesResponse series(
            @RequestParam UUID qrToken,
            @RequestParam UUID parameterId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "500") int limit,
            @RequestParam(required = false) String interval) {
        int normalizedLimit = Math.min(Math.max(limit, 1), 500);
        return readingService.series(qrToken, parameterId, from, to, normalizedLimit, interval);
    }

    private static ResponseEntity<Resource> evidenceResponse(StoredObject stored) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_JPEG);
        headers.setCacheControl("private, max-age=3600, no-transform");
        headers.set("X-Content-Type-Options", "nosniff");
        if (stored.contentLength() >= 0) {
            headers.setContentLength(stored.contentLength());
        }
        return ResponseEntity.ok().headers(headers).body(new StoredObjectResource(stored));
    }

    private void validateSubmitRequest(SubmitRoundReadingsRequest request) {
        Set<ConstraintViolation<SubmitRoundReadingsRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            List<LogbookErrorResponse.FieldErrorDetail> fields = violations.stream()
                    .map(v -> new LogbookErrorResponse.FieldErrorDetail(v.getPropertyPath().toString(), v.getMessage()))
                    .toList();
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Request validation failed",
                    HttpStatus.BAD_REQUEST,
                    fields);
        }
    }

    private ActorContext requireActor(HttpServletRequest httpRequest) {
        ActorContext actor = ActorContextHolder.current();
        if (actor.actorId() == null) {
            throw new IllegalStateException("Actor context missing");
        }
        return actor;
    }
}