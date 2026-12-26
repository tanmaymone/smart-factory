package com.factory.central.ingestion;

import com.factory.central.exportgate.ExportPermit;
import com.factory.central.exportgate.HistoryConcurrencyGate;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/telemetry")
public class TelemetryController {

    private final TelemetryIngestService ingestService;
    private final TelemetryQueryService queryService;
    private final HistoryConcurrencyGate historyGate;

    public TelemetryController(
            TelemetryIngestService ingestService,
            TelemetryQueryService queryService,
            HistoryConcurrencyGate historyGate) {
        this.ingestService = ingestService;
        this.queryService = queryService;
        this.historyGate = historyGate;
    }

    @PostMapping("/ingest")
    public ResponseEntity<IngestResponse> ingest(@RequestBody JsonNode body) {
        IngestResult result = ingestService.ingestHttp(body);
        if (result.bufferFull()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(IngestResponse.bufferFull());
        }
        if (result.accepted() >= 1) {
            return ResponseEntity.accepted().body(IngestResponse.accepted(result.accepted(), result.errors()));
        }
        String code = resolveRejectedCode(result.errors());
        return ResponseEntity.unprocessableEntity()
                .body(IngestResponse.rejected(code, "All readings were rejected", result.errors()));
    }

    @GetMapping("/latest")
    public List<LatestTagStateResponse> latest(
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) String tagCode) {
        return queryService.latestResponses(siteId, lineId, tagCode);
    }

    @GetMapping("/history")
    public List<TelemetryHistoryResponse> history(
            @RequestParam String siteId,
            @RequestParam String lineId,
            @RequestParam String tagCode,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) Integer limit) {
        try (ExportPermit ignored = historyGate.acquireOrThrow()) {
            return queryService.history(siteId, lineId, tagCode, from, to, limit).stream()
                    .map(TelemetryHistoryResponse::from)
                    .toList();
        }
    }

    @GetMapping("/history/stats")
    public TelemetryHistoryStatsResponse historyStats(
            @RequestParam String siteId,
            @RequestParam String lineId,
            @RequestParam String tagCode,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam String interval) {
        try (ExportPermit ignored = historyGate.acquireOrThrow()) {
            return queryService.historyStats(siteId, lineId, tagCode, from, to, interval);
        }
    }

    @GetMapping("/alarms")
    public List<LatestTagStateResponse> alarms(
            @RequestParam(required = false) String siteId, @RequestParam(required = false) String lineId) {
        return queryService.alarmResponses(siteId, lineId);
    }

    @GetMapping("/edge-status")
    public List<EdgeHealthResponse> edgeStatus(@RequestParam(required = false) String siteId) {
        return queryService.edgeStatus(siteId);
    }

    static String resolveRejectedCode(List<IngestReadingError> errors) {
        if (errors == null || errors.isEmpty()) {
            return IngestionErrorCode.VALIDATION_FAILED;
        }
        Set<String> codes = new HashSet<>();
        for (IngestReadingError error : errors) {
            codes.add(error.code());
        }
        if (codes.size() == 1) {
            return codes.iterator().next();
        }
        return IngestionErrorCode.INGEST_REJECTED;
    }
}
