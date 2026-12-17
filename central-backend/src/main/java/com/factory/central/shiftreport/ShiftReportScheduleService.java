package com.factory.central.shiftreport;

import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftRecipientResponse;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftRecipientWriteRequest;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftScheduleResponse;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftScheduleUpdateRequest;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftScheduleWriteRequest;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository.RecipientRow;
import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository.ScheduleRow;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShiftReportScheduleService {

    private final ShiftReportJdbcRepository repository;
    private final ShiftReportIdGenerator idGenerator;
    private final RegistryScopeLookup registryScopeLookup;
    private final RegistryLivenessService livenessService;
    private final ShiftReportAggregator aggregator;
    private final ShiftReportProperties properties;
    private final java.time.Clock clock;

    public ShiftReportScheduleService(
            ShiftReportJdbcRepository repository,
            ShiftReportIdGenerator idGenerator,
            RegistryScopeLookup registryScopeLookup,
            RegistryLivenessService livenessService,
            ShiftReportAggregator aggregator,
            ShiftReportProperties properties,
            java.time.Clock clock) {
        this.repository = repository;
        this.idGenerator = idGenerator;
        this.registryScopeLookup = registryScopeLookup;
        this.livenessService = livenessService;
        this.aggregator = aggregator;
        this.properties = properties;
        this.clock = clock;
    }

    public void assertEnabled() {
        if (!properties.isEnabled()) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_REPORTS_DISABLED, "Shift reports disabled", HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    @Transactional
    public ShiftScheduleResponse create(ShiftScheduleWriteRequest request, String ownerActorId) {
        assertEnabled();
        assertLiveAndTimezone(request.siteId(), request.lineId());
        Instant now = clock.instant();
        ScheduleRow row = new ScheduleRow(
                idGenerator.newId(),
                request.siteId().trim(),
                request.lineId().trim(),
                request.name().trim(),
                request.localStart(),
                request.localEnd(),
                request.weekdayMask(),
                request.enabled(),
                ownerActorId,
                now,
                now);
        try {
            repository.insertSchedule(row);
        } catch (DataIntegrityViolationException ex) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_SCHEDULE_NAME_EXISTS,
                    "Schedule name exists",
                    HttpStatus.CONFLICT);
        }
        return toResponse(row);
    }

    @Transactional(readOnly = true)
    public List<ShiftScheduleResponse> list(String siteId, String lineId) {
        return repository.listSchedules(siteId, lineId).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ShiftScheduleResponse get(UUID id) {
        return toResponse(requireSchedule(id));
    }

    @Transactional
    public ShiftScheduleResponse update(UUID id, ShiftScheduleUpdateRequest request) {
        assertEnabled();
        ScheduleRow existing = requireSchedule(id);
        Instant now = clock.instant();
        ScheduleRow updated = new ScheduleRow(
                existing.id(),
                existing.siteId(),
                existing.lineId(),
                request.name().trim(),
                request.localStart(),
                request.localEnd(),
                request.weekdayMask(),
                request.enabled(),
                existing.ownerActorId(),
                existing.createdAt(),
                now);
        repository.updateSchedule(updated);
        return toResponse(updated);
    }

    @Transactional
    public void delete(UUID id) {
        assertEnabled();
        repository.deleteSchedule(id);
    }

    @Transactional
    public ShiftRecipientResponse addRecipient(UUID scheduleId, ShiftRecipientWriteRequest request) {
        assertEnabled();
        requireSchedule(scheduleId);
        Instant now = clock.instant();
        RecipientRow row = new RecipientRow(idGenerator.newId(), scheduleId, request.email().trim(), request.enabled(), now);
        try {
            repository.insertRecipient(row);
        } catch (DataIntegrityViolationException ex) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_RECIPIENT_EXISTS, "Recipient exists", HttpStatus.CONFLICT);
        }
        return new ShiftRecipientResponse(row.id(), row.scheduleId(), row.email(), row.enabled(), row.createdAt());
    }

    @Transactional(readOnly = true)
    public List<ShiftRecipientResponse> listRecipients(UUID scheduleId) {
        return repository.listRecipients(scheduleId).stream()
                .map(r -> new ShiftRecipientResponse(r.id(), r.scheduleId(), r.email(), r.enabled(), r.createdAt()))
                .toList();
    }

    @Transactional
    public ShiftRecipientResponse updateRecipient(UUID scheduleId, UUID recipientId, ShiftRecipientWriteRequest request) {
        assertEnabled();
        requireSchedule(scheduleId);
        RecipientRow existing = repository.findRecipient(scheduleId, recipientId).orElseThrow(() -> new ShiftReportException(
                ShiftReportErrorCode.SHIFT_RECIPIENT_NOT_FOUND, "Recipient not found", HttpStatus.NOT_FOUND));
        try {
            repository.updateRecipient(recipientId, request.email().trim(), request.enabled());
        } catch (DataIntegrityViolationException ex) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_RECIPIENT_EXISTS, "Recipient exists", HttpStatus.CONFLICT);
        }
        return new ShiftRecipientResponse(
                existing.id(), scheduleId, request.email().trim(), request.enabled(), existing.createdAt());
    }

    @Transactional
    public void deleteRecipient(UUID scheduleId, UUID recipientId) {
        assertEnabled();
        requireSchedule(scheduleId);
        if (repository.findRecipient(scheduleId, recipientId).isEmpty()) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_RECIPIENT_NOT_FOUND, "Recipient not found", HttpStatus.NOT_FOUND);
        }
        repository.deleteRecipient(recipientId);
    }

    private ScheduleRow requireSchedule(UUID id) {
        return repository.findSchedule(id).orElseThrow(() -> new ShiftReportException(
                ShiftReportErrorCode.SHIFT_SCHEDULE_NOT_FOUND, "Schedule not found", HttpStatus.NOT_FOUND));
    }

    private void assertLiveAndTimezone(String siteId, String lineId) {
        if (!livenessService.isLineLive(siteId, lineId)) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_SCOPE_NOT_LIVE, "Site/line not active", HttpStatus.UNPROCESSABLE_ENTITY);
        }
        String tz = registryScopeLookup
                .findSite(siteId)
                .map(RegistryScopeLookup.SiteScopeInfo::timezone)
                .orElseThrow(() -> new ShiftReportException(
                        ShiftReportErrorCode.SHIFT_TIMEZONE_INVALID, "Site not found", HttpStatus.UNPROCESSABLE_ENTITY));
        aggregator.requireZone(tz);
    }

    private ShiftScheduleResponse toResponse(ScheduleRow row) {
        String tz =
                registryScopeLookup.findSite(row.siteId()).map(RegistryScopeLookup.SiteScopeInfo::timezone).orElse("");
        return new ShiftScheduleResponse(
                row.id(),
                row.siteId(),
                row.lineId(),
                row.name(),
                row.localStart(),
                row.localEnd(),
                row.weekdayMask(),
                row.enabled(),
                row.ownerActorId(),
                tz,
                row.createdAt(),
                row.updatedAt());
    }
}