package com.factory.central.command;

import com.factory.central.access.ActorContextHolder;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.factory.central.command.CriticalWriteDtos.CriticalWritePage;
import com.factory.central.command.CriticalWriteDtos.CriticalWriteRejectRequest;
import com.factory.central.command.CriticalWriteDtos.CriticalWriteRejectResponse;
import com.factory.central.command.CriticalWriteDtos.CriticalWriteSummary;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/commands")
public class CommandController {

    private final CommandService commandService;
    private final CriticalWriteService criticalWriteService;

    public CommandController(CommandService commandService, CriticalWriteService criticalWriteService) {
        this.commandService = commandService;
        this.criticalWriteService = criticalWriteService;
    }

    @PostMapping
    public ResponseEntity<CommandAcceptedResponse> submit(@Valid @RequestBody CommandRequest request) {
        CommandAcceptedResponse response = commandService.submit(ActorContextHolder.current(), request);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/audit")
    public CommandAuditPageResponse audit(
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) String tagCode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String requestedBy,
            @RequestParam(required = false) String createdFrom,
            @RequestParam(required = false) String createdTo,
            @RequestParam(required = false) String originType,
            @RequestParam(required = false) java.util.UUID batchRunId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return commandService.listAudit(
                siteId,
                lineId,
                tagCode,
                status,
                requestedBy,
                createdFrom,
                createdTo,
                originType,
                batchRunId,
                page,
                size);
    }

    @GetMapping("/approvals")
    public CriticalWritePage approvals(
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) String tagCode,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String requestedBy,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return criticalWriteService.list(siteId, lineId, tagCode, status, requestedBy, page, size);
    }

    @GetMapping("/approvals/{id}")
    public CriticalWriteSummary approvalDetail(@PathVariable UUID id) {
        return criticalWriteService.get(id);
    }

    @PostMapping("/approvals/{id}/approve")
    public ResponseEntity<CommandAcceptedResponse> approve(@PathVariable UUID id) {
        CommandAcceptedResponse response =
                criticalWriteService.approve(ActorContextHolder.current(), id);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @PostMapping("/approvals/{id}/reject")
    public CriticalWriteRejectResponse reject(
            @PathVariable UUID id, @RequestBody CriticalWriteRejectRequest body) {
        return criticalWriteService.reject(ActorContextHolder.current(), id, body);
    }
}
