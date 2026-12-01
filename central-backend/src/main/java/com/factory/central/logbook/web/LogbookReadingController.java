package com.factory.central.logbook.web;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorContextHolder;
import com.factory.central.logbook.auth.RoundStepUpTokenService;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.service.LogbookReadingService;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingHistoryPageResponse;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.ReadingSeriesResponse;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsRequest;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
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

    public LogbookReadingController(
            LogbookReadingService readingService,
            RoundStepUpTokenService stepUpTokenService,
            ObjectMapper objectMapper) {
        this.readingService = readingService;
        this.stepUpTokenService = stepUpTokenService;
        this.objectMapper = objectMapper;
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
        SubmitRoundReadingsRequest request = objectMapper.readValue(payloadJson, SubmitRoundReadingsRequest.class);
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

    @GetMapping("/series")
    public ReadingSeriesResponse series(
            @RequestParam UUID qrToken,
            @RequestParam UUID parameterId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "500") int limit) {
        int normalizedLimit = Math.min(Math.max(limit, 1), 500);
        return readingService.series(qrToken, parameterId, from, to, normalizedLimit);
    }

    private ActorContext requireActor(HttpServletRequest httpRequest) {
        ActorContext actor = ActorContextHolder.current();
        if (actor.actorId() == null) {
            throw new IllegalStateException("Actor context missing");
        }
        return actor;
    }
}