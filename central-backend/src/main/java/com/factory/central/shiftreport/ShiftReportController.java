package com.factory.central.shiftreport;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.exportgate.ExportConcurrencyGate;
import com.factory.central.exportgate.ExportPermit;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftRecipientWriteRequest;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportTriggerRequest;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftScheduleUpdateRequest;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftScheduleWriteRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/shift-reports")
public class ShiftReportController {

    private final ShiftReportScheduleService scheduleService;
    private final ShiftReportExecutionService executionService;
    private final ExportConcurrencyGate exportGate;

    public ShiftReportController(
            ShiftReportScheduleService scheduleService,
            ShiftReportExecutionService executionService,
            ExportConcurrencyGate exportGate) {
        this.scheduleService = scheduleService;
        this.executionService = executionService;
        this.exportGate = exportGate;
    }

    @PostMapping("/schedules")
    public ResponseEntity<ShiftReportDtos.ShiftScheduleResponse> createSchedule(
            @Valid @RequestBody ShiftScheduleWriteRequest request) {
        scheduleService.assertEnabled();
        var response = scheduleService.create(request, ActorContextHolder.current().actorId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/schedules")
    public List<ShiftReportDtos.ShiftScheduleResponse> listSchedules(
            @RequestParam String siteId, @RequestParam String lineId) {
        return scheduleService.list(siteId, lineId);
    }

    @GetMapping("/schedules/{scheduleId}")
    public ShiftReportDtos.ShiftScheduleResponse getSchedule(@PathVariable UUID scheduleId) {
        return scheduleService.get(scheduleId);
    }

    @PutMapping("/schedules/{scheduleId}")
    public ShiftReportDtos.ShiftScheduleResponse updateSchedule(
            @PathVariable UUID scheduleId, @Valid @RequestBody ShiftScheduleUpdateRequest request) {
        scheduleService.assertEnabled();
        return scheduleService.update(scheduleId, request);
    }

    @DeleteMapping("/schedules/{scheduleId}")
    public ResponseEntity<Void> deleteSchedule(@PathVariable UUID scheduleId) {
        scheduleService.assertEnabled();
        scheduleService.delete(scheduleId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/schedules/{scheduleId}/recipients")
    public List<ShiftReportDtos.ShiftRecipientResponse> listRecipients(@PathVariable UUID scheduleId) {
        return scheduleService.listRecipients(scheduleId);
    }

    @PostMapping("/schedules/{scheduleId}/recipients")
    public ResponseEntity<ShiftReportDtos.ShiftRecipientResponse> addRecipient(
            @PathVariable UUID scheduleId, @Valid @RequestBody ShiftRecipientWriteRequest request) {
        scheduleService.assertEnabled();
        var response = scheduleService.addRecipient(scheduleId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/schedules/{scheduleId}/recipients/{recipientId}")
    public ShiftReportDtos.ShiftRecipientResponse updateRecipient(
            @PathVariable UUID scheduleId,
            @PathVariable UUID recipientId,
            @Valid @RequestBody ShiftRecipientWriteRequest request) {
        scheduleService.assertEnabled();
        return scheduleService.updateRecipient(scheduleId, recipientId, request);
    }

    @DeleteMapping("/schedules/{scheduleId}/recipients/{recipientId}")
    public ResponseEntity<Void> deleteRecipient(@PathVariable UUID scheduleId, @PathVariable UUID recipientId) {
        scheduleService.assertEnabled();
        scheduleService.deleteRecipient(scheduleId, recipientId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/schedules/{scheduleId}/dry-run")
    public ShiftReportDtos.ShiftReportDryRunResponse dryRun(
            @PathVariable UUID scheduleId, @RequestBody(required = false) ShiftReportTriggerRequest request) {
        scheduleService.assertEnabled();
        return executionService.dryRun(scheduleId, request == null ? new ShiftReportTriggerRequest(null, null) : request);
    }

    @PostMapping("/schedules/{scheduleId}/runs")
    public ResponseEntity<ShiftReportDtos.ShiftReportRunResponse> run(
            @PathVariable UUID scheduleId, @RequestBody(required = false) ShiftReportTriggerRequest request) {
        scheduleService.assertEnabled();
        try (ExportPermit ignored = exportGate.acquireOrThrow()) {
            var response = executionService.runManual(
                    scheduleId, request == null ? new ShiftReportTriggerRequest(null, null) : request);
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        }
    }

    @GetMapping("/runs")
    public ShiftReportDtos.ShiftReportRunPageResponse listRuns(
            @RequestParam String siteId,
            @RequestParam String lineId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return executionService.listRuns(siteId, lineId, page, size);
    }

    @GetMapping("/runs/{runId}")
    public ShiftReportDtos.ShiftReportRunResponse getRun(@PathVariable UUID runId) {
        return executionService.getRun(runId);
    }
}