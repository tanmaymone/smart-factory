package com.factory.central.logbook.service;

import com.factory.central.access.ActorContext;
import com.factory.central.access.ActorLookup;
import com.factory.central.access.ActorRole;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.persistence.LogbookAssignmentJdbcRepository;
import com.factory.central.logbook.persistence.LogbookAssignmentJdbcRepository.AssignmentRow;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.CreateAssignmentRequest;
import com.factory.central.logbook.web.dto.LogbookCorrectionDtos.OperatorSupervisorAssignmentResponse;
import com.factory.central.registry.RegistryScopeLookup;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookAssignmentService {

    private final LogbookAssignmentJdbcRepository assignmentRepository;
    private final ActorLookup actorLookup;
    private final RegistryScopeLookup scopeLookup;
    private final LogbookAuditService auditService;
    private final Clock clock;

    public LogbookAssignmentService(
            LogbookAssignmentJdbcRepository assignmentRepository,
            ActorLookup actorLookup,
            RegistryScopeLookup scopeLookup,
            LogbookAuditService auditService,
            Clock clock) {
        this.assignmentRepository = assignmentRepository;
        this.actorLookup = actorLookup;
        this.scopeLookup = scopeLookup;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<OperatorSupervisorAssignmentResponse> list(
            String siteId, String supervisorActorId, String operatorActorId) {
        List<AssignmentRow> rows = assignmentRepository.findAll(siteId, supervisorActorId, operatorActorId);
        Set<String> actorIds = new HashSet<>();
        for (AssignmentRow row : rows) {
            actorIds.add(row.operatorActorId());
            actorIds.add(row.supervisorActorId());
        }
        Map<String, ActorLookup.ActorSummary> actors = actorLookup.findAllByActorIds(actorIds);
        List<OperatorSupervisorAssignmentResponse> out = new ArrayList<>();
        for (AssignmentRow row : rows) {
            out.add(toResponse(row, actors));
        }
        return List.copyOf(out);
    }

    @Transactional
    public OperatorSupervisorAssignmentResponse assign(ActorContext admin, CreateAssignmentRequest request) {
        String operatorId = request.operatorActorId().trim();
        String supervisorId = request.supervisorActorId().trim();
        String siteId = request.siteId().trim();
        if (operatorId.equals(supervisorId)) {
            throw roleInvalid("operatorActorId", "operator and supervisor must differ");
        }
        scopeLookup
                .findSite(siteId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.SITE_NOT_FOUND, "Site not found", HttpStatus.NOT_FOUND));
        ActorLookup.ActorSummary operator = requireActorRole(operatorId, ActorRole.OPERATOR, "operatorActorId");
        ActorLookup.ActorSummary supervisor =
                requireActorRole(supervisorId, ActorRole.SUPERVISOR, "supervisorActorId");
        try {
            assignmentRepository.insert(operatorId, supervisorId, siteId, admin.actorId(), clock.instant());
        } catch (DataIntegrityViolationException ex) {
            throw new LogbookException(
                    LogbookErrorCode.ASSIGNMENT_ALREADY_EXISTS,
                    "Assignment already exists",
                    HttpStatus.CONFLICT);
        }
        auditService.record(
                "assignment",
                "ASSIGNED",
                siteId,
                null,
                operatorId + "|" + supervisorId + "|" + siteId,
                admin.actorId(),
                "Assigned supervisor " + supervisor.displayName() + " to operator " + operator.displayName(),
                Map.of(
                        "operatorActorId", operatorId,
                        "supervisorActorId", supervisorId,
                        "siteId", siteId));
        return new OperatorSupervisorAssignmentResponse(
                operatorId,
                operator.displayName(),
                supervisorId,
                supervisor.displayName(),
                siteId,
                admin.actorId(),
                clock.instant());
    }

    @Transactional
    public void unassign(ActorContext admin, String operatorActorId, String supervisorActorId, String siteId) {
        if (!assignmentRepository.exists(
                operatorActorId.trim(), supervisorActorId.trim(), siteId.trim())) {
            throw new LogbookException(
                    LogbookErrorCode.ASSIGNMENT_NOT_FOUND, "Assignment not found", HttpStatus.NOT_FOUND);
        }
        assignmentRepository.delete(operatorActorId.trim(), supervisorActorId.trim(), siteId.trim());
        auditService.record(
                "assignment",
                "UNASSIGNED",
                siteId.trim(),
                null,
                operatorActorId.trim() + "|" + supervisorActorId.trim() + "|" + siteId.trim(),
                admin.actorId(),
                "Removed operator-supervisor assignment",
                Map.of(
                        "operatorActorId", operatorActorId.trim(),
                        "supervisorActorId", supervisorActorId.trim(),
                        "siteId", siteId.trim()));
    }

    private ActorLookup.ActorSummary requireActorRole(String actorId, ActorRole expected, String field) {
        ActorLookup.ActorSummary actor = actorLookup
                .findByActorId(actorId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.ACTOR_NOT_FOUND, "Actor not found", HttpStatus.NOT_FOUND));
        if (!actor.enabled()) {
            throw new LogbookException(
                    LogbookErrorCode.ACTOR_DISABLED,
                    "Actor account is disabled",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(field, "actor is disabled")));
        }
        if (actor.role() != expected) {
            throw roleInvalid(field, "must have " + expected + " role");
        }
        return actor;
    }

    private static LogbookException roleInvalid(String field, String message) {
        return new LogbookException(
                LogbookErrorCode.ASSIGNMENT_ROLE_INVALID,
                "Invalid assignment actor role",
                HttpStatus.UNPROCESSABLE_ENTITY,
                List.of(new LogbookErrorResponse.FieldErrorDetail(field, message)));
    }

    private static OperatorSupervisorAssignmentResponse toResponse(
            AssignmentRow row, Map<String, ActorLookup.ActorSummary> actors) {
        ActorLookup.ActorSummary op = actors.get(row.operatorActorId());
        ActorLookup.ActorSummary sup = actors.get(row.supervisorActorId());
        return new OperatorSupervisorAssignmentResponse(
                row.operatorActorId(),
                op == null ? row.operatorActorId() : op.displayName(),
                row.supervisorActorId(),
                sup == null ? row.supervisorActorId() : sup.displayName(),
                row.siteId(),
                row.assignedBy(),
                row.assignedAt());
    }
}