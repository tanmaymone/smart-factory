package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.domain.LogbookArea;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.persistence.LogbookAreaRepository;
import com.factory.central.logbook.web.dto.LogbookAreaDtos.LogbookAreaCreateRequest;
import com.factory.central.logbook.web.dto.LogbookAreaDtos.LogbookAreaRenameRequest;
import com.factory.central.logbook.web.dto.LogbookAreaDtos.LogbookAreaResponse;
import com.factory.central.registry.RegistryScopeLookup;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookAreaAdminService {

    private final LogbookAreaRepository areaRepository;
    private final RegistryScopeLookup scopeLookup;
    private final LogbookIdGenerator idGenerator;
    private final Clock clock;

    public LogbookAreaAdminService(
            LogbookAreaRepository areaRepository,
            RegistryScopeLookup scopeLookup,
            LogbookIdGenerator idGenerator,
            Clock clock) {
        this.areaRepository = areaRepository;
        this.scopeLookup = scopeLookup;
        this.idGenerator = idGenerator;
        this.clock = clock;
    }

    @Transactional
    public LogbookAreaResponse create(LogbookAreaCreateRequest request) {
        validateScope(request.siteId(), request.lineId());
        String name = normalizeName(request.name());
        Instant now = clock.instant();
        LogbookArea area = new LogbookArea(idGenerator.newId(), request.siteId(), request.lineId(), name, now);
        try {
            areaRepository.insert(area);
        } catch (DataIntegrityViolationException ex) {
            throw new LogbookException(
                    LogbookErrorCode.AREA_NAME_CONFLICT,
                    "Area name already exists",
                    HttpStatus.CONFLICT);
        }
        return toResponse(area);
    }

    @Transactional
    public LogbookAreaResponse rename(UUID areaId, LogbookAreaRenameRequest request, String siteId, String lineId) {
        validateScope(siteId, lineId);
        LogbookArea area = areaRepository
                .findById(areaId)
                .filter(a -> a.getSiteId().equals(siteId) && a.getLineId().equals(lineId))
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.AREA_NOT_FOUND, "Area not found", HttpStatus.NOT_FOUND));
        String name = normalizeName(request.name());
        area.rename(name, clock.instant());
        try {
            if (areaRepository.update(area) != 1) {
                throw new LogbookException(
                        LogbookErrorCode.AREA_NOT_FOUND, "Area not found", HttpStatus.NOT_FOUND);
            }
        } catch (DataIntegrityViolationException ex) {
            throw new LogbookException(
                    LogbookErrorCode.AREA_NAME_CONFLICT,
                    "Area name already exists",
                    HttpStatus.CONFLICT);
        }
        return toResponse(area);
    }

    private void validateScope(String siteId, String lineId) {
        scopeLookup
                .findLine(siteId, lineId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.LINE_NOT_FOUND,
                        "Line not found: " + siteId + "/" + lineId,
                        HttpStatus.NOT_FOUND));
    }

    private static String normalizeName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "Invalid value for parameter 'name'",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("name", "name is required")));
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 128) {
            throw new LogbookException(
                    LogbookErrorCode.INVALID_PARAMETER,
                    "Invalid value for parameter 'name'",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("name", "name must be <= 128 characters")));
        }
        return trimmed;
    }

    private static LogbookAreaResponse toResponse(LogbookArea area) {
        return new LogbookAreaResponse(area.getId(), area.getSiteId(), area.getLineId(), area.getName());
    }
}