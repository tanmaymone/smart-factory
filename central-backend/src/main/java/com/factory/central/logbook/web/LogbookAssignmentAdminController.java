package com.factory.central.logbook.web;

import com.factory.central.access.ActorContextHolder;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.service.LogbookAssignmentService;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CreateAssignmentRequest;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.OperatorSupervisorAssignmentResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/admin/assignments")
public class LogbookAssignmentAdminController {

    private final LogbookAssignmentService assignmentService;

    public LogbookAssignmentAdminController(LogbookAssignmentService assignmentService) {
        this.assignmentService = assignmentService;
    }

    @GetMapping
    public List<OperatorSupervisorAssignmentResponse> list(
            @RequestParam(required = false) String siteId,
            @RequestParam(required = false) String supervisorActorId,
            @RequestParam(required = false) String operatorActorId) {
        return assignmentService.list(siteId, supervisorActorId, operatorActorId);
    }

    @PostMapping
    public ResponseEntity<OperatorSupervisorAssignmentResponse> create(
            @Valid @RequestBody CreateAssignmentRequest request) {
        OperatorSupervisorAssignmentResponse body =
                assignmentService.assign(ActorContextHolder.current(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @DeleteMapping
    public ResponseEntity<Void> delete(
            @RequestParam String operatorActorId,
            @RequestParam String supervisorActorId,
            @RequestParam String siteId) {
        if (operatorActorId.isBlank() || supervisorActorId.isBlank() || siteId.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Assignment query parameters are required", HttpStatus.BAD_REQUEST);
        }
        assignmentService.unassign(ActorContextHolder.current(), operatorActorId, supervisorActorId, siteId);
        return ResponseEntity.noContent().build();
    }
}