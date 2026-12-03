package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookArea;
import com.factory.central.logbook.domain.LogbookEquipment;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.domain.LogbookParameter;
import com.factory.central.logbook.excel.CatalogXlsxParser;
import com.factory.central.logbook.excel.CatalogXlsxRow;
import com.factory.central.logbook.excel.CatalogXlsxWriter;
import com.factory.central.logbook.persistence.LogbookAreaRepository;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.persistence.LogbookReadingRepository;
import com.factory.central.logbook.web.dto.LogbookDtos;
import com.factory.central.logbook.web.dto.LogbookDtos.CatalogImportResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.EquipmentByQrResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.LogbookEquipmentResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.LogbookParameterResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.UpdateLogbookParameterRequest;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.ingestion.LatestTelemetryReader.TagScopeKey;
import com.factory.central.logbook.web.dto.LinkedTelemetryView;
import com.factory.central.registry.ActiveTagLookup;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineScopeInfo;
import com.factory.central.registry.RegistryScopeLookup.TagScopeInfo;
import com.github.f4b6a3.uuid.UuidCreator;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LogbookCatalogService {

    private final LogbookAreaRepository areaRepository;
    private final LogbookEquipmentRepository equipmentRepository;
    private final LogbookParameterRepository parameterRepository;
    private final LogbookReadingRepository readingRepository;
    private final RegistryScopeLookup scopeLookup;
    private final RegistryLivenessService livenessService;
    private final CatalogXlsxParser catalogParser;
    private final CatalogXlsxWriter catalogWriter;
    private final LogbookIdGenerator idGenerator;
    private final LogbookProperties properties;
    private final LogbookAuditService auditService;
    private final LogbookLinkedTelemetryService linkedTelemetryService;
    private final ActiveTagLookup activeTagLookup;
    private final Clock clock;

    public LogbookCatalogService(
            LogbookAreaRepository areaRepository,
            LogbookEquipmentRepository equipmentRepository,
            LogbookParameterRepository parameterRepository,
            LogbookReadingRepository readingRepository,
            RegistryScopeLookup scopeLookup,
            RegistryLivenessService livenessService,
            CatalogXlsxParser catalogParser,
            CatalogXlsxWriter catalogWriter,
            LogbookIdGenerator idGenerator,
            LogbookProperties properties,
            LogbookAuditService auditService,
            LogbookLinkedTelemetryService linkedTelemetryService,
            ActiveTagLookup activeTagLookup,
            Clock clock) {
        this.areaRepository = areaRepository;
        this.equipmentRepository = equipmentRepository;
        this.parameterRepository = parameterRepository;
        this.readingRepository = readingRepository;
        this.scopeLookup = scopeLookup;
        this.livenessService = livenessService;
        this.catalogParser = catalogParser;
        this.catalogWriter = catalogWriter;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.auditService = auditService;
        this.linkedTelemetryService = linkedTelemetryService;
        this.activeTagLookup = activeTagLookup;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public EquipmentByQrResponse findByQr(UUID qrToken) {
        LogbookEquipment equipment = equipmentRepository
                .findByQrToken(qrToken)
                .filter(LogbookEquipment::isActive)
                .orElseThrow(() -> notFoundEquipment());
        if (!livenessService.isLineLive(equipment.getSiteId(), equipment.getLineId())) {
            throw new LogbookException(
                    LogbookErrorCode.LINE_NOT_ACTIVE,
                    "Site and line must be ACTIVE for round equipment",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        LineScopeInfo line = requireLine(equipment.getSiteId(), equipment.getLineId());
        String areaName = resolveAreaName(equipment.getAreaId());
        List<LogbookParameter> paramEntities =
                parameterRepository.findByEquipmentIdAndActiveTrueOrderByNameAsc(equipment.getId());
        // Field Enter: live snapshot only — client evaluates discrepancy from in-progress input (see M5.7 in architecture.md).
        List<LogbookParameterResponse> parameters = enrichParameterResponses(
                equipment.getSiteId(),
                equipment.getLineId(),
                paramEntities,
                Map.of());
        return new EquipmentByQrResponse(
                equipment.getId(),
                equipment.getSiteId(),
                equipment.getLineId(),
                line.siteName(),
                line.lineName(),
                areaName,
                equipment.getBusinessId(),
                equipment.getQrToken(),
                qrUrl(equipment.getQrToken()),
                equipment.isActive(),
                parameters);
    }

    @Transactional(readOnly = true)
    public List<LogbookEquipmentResponse> listEquipment(
            String siteId, String lineId, String areaFilter, boolean includeInactive) {
        String normalizedSite = requireNonBlank(siteId, "siteId");
        String normalizedLine = lineId == null || lineId.isBlank() ? null : lineId.trim();
        if (normalizedLine != null) {
            requireLine(normalizedSite, normalizedLine);
        }
        List<LogbookEquipment> equipment =
                equipmentRepository.findScoped(normalizedSite, normalizedLine, !includeInactive);
        Map<UUID, String> areaNames = loadAreaNames(equipment);
        List<LogbookEquipmentResponse> out = new ArrayList<>();
        for (LogbookEquipment row : equipment) {
            String areaName = row.getAreaId() == null ? null : areaNames.get(row.getAreaId());
            if (areaFilter != null
                    && !areaFilter.isBlank()
                    && (areaName == null || !areaName.equalsIgnoreCase(areaFilter.trim()))) {
                continue;
            }
            LineScopeInfo line = requireLine(row.getSiteId(), row.getLineId());
            List<LogbookParameterResponse> params = enrichParameterResponses(
                    row.getSiteId(), row.getLineId(), parameterRepository.findByEquipmentIdOrderByNameAsc(row.getId()), Map.of());
            out.add(new LogbookEquipmentResponse(
                    row.getId(),
                    row.getSiteId(),
                    row.getLineId(),
                    row.getAreaId(),
                    areaName,
                    line.siteName(),
                    line.lineName(),
                    row.getBusinessId(),
                    row.getQrToken(),
                    qrUrl(row.getQrToken()),
                    row.isActive(),
                    row.getCreatedAt(),
                    row.getUpdatedAt(),
                    params));
        }
        return List.copyOf(out);
    }

    @Transactional
    public CatalogImportResponse importCatalog(String siteId, String lineId, MultipartFile file) {
        String normalizedSite = requireNonBlank(siteId, "siteId");
        String normalizedLine = requireNonBlank(lineId, "lineId");
        LineScopeInfo line = requireLine(normalizedSite, normalizedLine);
        if (line.siteLifecycle() == RegistryLifecycle.ARCHIVED
                || line.lineLifecycle() == RegistryLifecycle.ARCHIVED) {
            throw new LogbookException(
                    LogbookErrorCode.LINE_ARCHIVED,
                    "Cannot import catalog for archived site or line",
                    HttpStatus.CONFLICT);
        }
        List<CatalogXlsxRow> rows = catalogParser.parse(file);
        Instant now = clock.instant();
        int areasCreated = 0;
        int equipmentCreated = 0;
        int equipmentUpdated = 0;
        int parametersCreated = 0;
        int parametersUpdated = 0;
        for (CatalogXlsxRow row : rows) {
            Optional<LogbookArea> existingArea =
                    areaRepository.findBySiteIdAndLineIdAndName(normalizedSite, normalizedLine, row.area().trim());
            LogbookArea area;
            if (existingArea.isPresent()) {
                area = existingArea.get();
            } else {
                area = areaRepository.save(new LogbookArea(
                        idGenerator.newId(), normalizedSite, normalizedLine, row.area().trim(), now));
                areasCreated++;
            }
            Optional<LogbookEquipment> existingEquipment = equipmentRepository.findBySiteIdAndLineIdAndBusinessId(
                    normalizedSite, normalizedLine, row.equipmentId().trim());
            LogbookEquipment equipment;
            if (existingEquipment.isPresent()) {
                equipment = existingEquipment.get();
                equipment.setAreaId(area.getId());
                equipment.touch(now);
                equipmentRepository.save(equipment);
                equipmentUpdated++;
            } else {
                equipment = new LogbookEquipment(
                        idGenerator.newId(),
                        normalizedSite,
                        normalizedLine,
                        area.getId(),
                        row.equipmentId().trim(),
                        UuidCreator.getTimeOrderedEpoch(),
                        now);
                equipmentRepository.save(equipment);
                equipmentCreated++;
            }
            Optional<LogbookParameter> existingParam =
                    parameterRepository.findByEquipmentIdAndName(equipment.getId(), row.parameter().trim());
            if (existingParam.isPresent()) {
                LogbookParameter param = existingParam.get();
                param.setUnit(blankToNull(row.unit()));
                param.setMinValue(row.minValue());
                param.setMaxValue(row.maxValue());
                param.touch(now);
                parameterRepository.save(param);
                parametersUpdated++;
            } else {
                LogbookParameter param = new LogbookParameter(
                        idGenerator.newId(),
                        equipment.getId(),
                        row.parameter().trim(),
                        blankToNull(row.unit()),
                        row.minValue(),
                        row.maxValue(),
                        now);
                parameterRepository.save(param);
                parametersCreated++;
            }
        }
        CatalogImportResponse response = new CatalogImportResponse(
                normalizedSite,
                normalizedLine,
                rows.size(),
                areasCreated,
                equipmentCreated,
                equipmentUpdated,
                parametersCreated,
                parametersUpdated);
        if (areasCreated > 0) {
            auditService.recordCurrentActor(
                    "area",
                    "CREATED",
                    normalizedSite,
                    normalizedLine,
                    normalizedSite + "|" + normalizedLine,
                    "Imported logbook areas (" + areasCreated + " created)",
                    Map.of("areasCreated", areasCreated));
        }
        if (equipmentCreated > 0 || equipmentUpdated > 0) {
            auditService.recordCurrentActor(
                    "equipment",
                    equipmentCreated > 0 ? "CREATED" : "UPDATED",
                    normalizedSite,
                    normalizedLine,
                    normalizedLine,
                    "Catalog import equipment changes",
                    Map.of("equipmentCreated", equipmentCreated, "equipmentUpdated", equipmentUpdated));
        }
        if (parametersCreated > 0 || parametersUpdated > 0) {
            auditService.recordCurrentActor(
                    "parameter",
                    parametersCreated > 0 ? "CREATED" : "UPDATED",
                    normalizedSite,
                    normalizedLine,
                    normalizedLine,
                    "Catalog import parameter changes",
                    Map.of("parametersCreated", parametersCreated, "parametersUpdated", parametersUpdated));
        }
        return response;
    }

    @Transactional(readOnly = true)
    public byte[] exportCatalog(String siteId, String lineId) throws IOException {
        requireLine(requireNonBlank(siteId, "siteId"), requireNonBlank(lineId, "lineId"));
        List<LogbookEquipment> equipment =
                equipmentRepository.findScoped(siteId.trim(), lineId.trim(), false);
        Map<UUID, String> areaNames = loadAreaNames(equipment);
        List<CatalogXlsxRow> rows = new ArrayList<>();
        for (LogbookEquipment eq : equipment) {
            String area = eq.getAreaId() == null ? "" : nullToEmpty(areaNames.get(eq.getAreaId()));
            for (LogbookParameter param : parameterRepository.findByEquipmentIdOrderByNameAsc(eq.getId())) {
                rows.add(new CatalogXlsxRow(
                        0,
                        eq.getBusinessId(),
                        area,
                        param.getName(),
                        nullToEmpty(param.getUnit()),
                        param.getMinValue(),
                        param.getMaxValue()));
            }
        }
        return catalogWriter.exportRows(rows);
    }

    public byte[] catalogTemplate() throws IOException {
        return catalogWriter.template();
    }

    @Transactional
    public LogbookParameterResponse updateParameter(UUID parameterId, UpdateLogbookParameterRequest request) {
        LogbookParameter parameter = parameterRepository
                .findById(parameterId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.PARAMETER_NOT_FOUND,
                        "Logbook parameter not found",
                        HttpStatus.NOT_FOUND));
        LogbookEquipment equipment = equipmentRepository
                .findById(parameter.getEquipmentId())
                .orElseThrow(this::notFoundEquipment);
        if (request.unit() != null) {
            parameter.setUnit(blankToNull(request.unit()));
        }
        if (request.minValue() != null || request.maxValue() != null) {
            Double min = request.minValue() != null ? request.minValue() : parameter.getMinValue();
            Double max = request.maxValue() != null ? request.maxValue() : parameter.getMaxValue();
            assertBounds(min, max);
            parameter.setMinValue(min);
            parameter.setMaxValue(max);
        }
        if (request.active() != null) {
            parameter.setActive(request.active());
        }
        if (Boolean.TRUE.equals(request.clearDiscrepancyDelta())) {
            parameter.setDiscrepancyDelta(null);
        } else if (request.discrepancyDelta() != null) {
            Double delta = request.discrepancyDelta();
            if (!Double.isFinite(delta) || delta <= 0) {
                throw discrepancyDeltaError();
            }
            parameter.setDiscrepancyDelta(delta);
        }
        if (Boolean.TRUE.equals(request.clearLinkedTag())) {
            parameter.setLinkedTagId(null);
        } else if (request.linkedTagId() != null) {
            UUID tagId = request.linkedTagId();
            applyLinkedTag(parameter, equipment, tagId);
        }
        parameter.touch(clock.instant());
        LogbookParameter saved = parameterRepository.save(parameter);
        auditService.recordCurrentActor(
                "parameter",
                "UPDATED",
                equipment.getSiteId(),
                equipment.getLineId(),
                saved.getId().toString(),
                "Updated logbook parameter " + saved.getName(),
                Map.of("parameterId", saved.getId().toString()));
        return enrichParameterResponses(
                        equipment.getSiteId(),
                        equipment.getLineId(),
                        List.of(saved),
                        Map.of())
                .getFirst();
    }

    @Transactional
    public void deleteEquipment(UUID equipmentId) {
        LogbookEquipment equipment = equipmentRepository
                .findById(equipmentId)
                .orElseThrow(this::notFoundEquipment);
        if (readingRepository.existsByEquipmentId(equipmentId)) {
            equipment.setActive(false);
            equipment.touch(clock.instant());
            equipmentRepository.save(equipment);
            for (LogbookParameter param : parameterRepository.findByEquipmentIdOrderByNameAsc(equipmentId)) {
                param.setActive(false);
                param.touch(clock.instant());
                parameterRepository.save(param);
            }
            auditService.recordCurrentActor(
                    "equipment",
                    "DEACTIVATED",
                    equipment.getSiteId(),
                    equipment.getLineId(),
                    equipment.getId().toString(),
                    "Deactivated equipment " + equipment.getBusinessId(),
                    Map.of("equipmentId", equipment.getId().toString()));
            return;
        }
        parameterRepository.deleteByEquipmentId(equipment.getId());
        equipmentRepository.delete(equipment);
        auditService.recordCurrentActor(
                "equipment",
                "DELETED",
                equipment.getSiteId(),
                equipment.getLineId(),
                equipment.getId().toString(),
                "Deleted equipment " + equipment.getBusinessId(),
                Map.of("equipmentId", equipment.getId().toString()));
    }

    @Transactional
    public void deleteParameter(UUID parameterId) {
        LogbookParameter parameter = parameterRepository
                .findById(parameterId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.PARAMETER_NOT_FOUND,
                        "Logbook parameter not found",
                        HttpStatus.NOT_FOUND));
        LogbookEquipment equipment = equipmentRepository
                .findById(parameter.getEquipmentId())
                .orElseThrow(this::notFoundEquipment);
        if (readingRepository.existsByParameterId(parameterId)) {
            parameter.setActive(false);
            parameter.touch(clock.instant());
            parameterRepository.save(parameter);
            auditService.recordCurrentActor(
                    "parameter",
                    "DEACTIVATED",
                    equipment.getSiteId(),
                    equipment.getLineId(),
                    parameter.getId().toString(),
                    "Deactivated parameter " + parameter.getName(),
                    Map.of("parameterId", parameter.getId().toString()));
            return;
        }
        parameterRepository.delete(parameter);
        auditService.recordCurrentActor(
                "parameter",
                "DELETED",
                equipment.getSiteId(),
                equipment.getLineId(),
                parameter.getId().toString(),
                "Deleted parameter " + parameter.getName(),
                Map.of("parameterId", parameter.getId().toString()));
    }

    private LineScopeInfo requireLine(String siteId, String lineId) {
        return scopeLookup
                .findLine(siteId, lineId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.LINE_NOT_FOUND,
                        "Line not found: " + siteId + "/" + lineId,
                        HttpStatus.NOT_FOUND));
    }

    private Map<UUID, String> loadAreaNames(List<LogbookEquipment> equipment) {
        Map<UUID, String> names = new HashMap<>();
        for (LogbookEquipment row : equipment) {
            if (row.getAreaId() != null) {
                areaRepository.findById(row.getAreaId()).ifPresent(a -> names.put(a.getId(), a.getName()));
            }
        }
        return names;
    }

    private String resolveAreaName(UUID areaId) {
        if (areaId == null) {
            return null;
        }
        return areaRepository.findById(areaId).map(LogbookArea::getName).orElse(null);
    }

    List<LogbookParameterResponse> enrichParameterResponses(
            String siteId,
            String lineId,
            List<LogbookParameter> params,
            Map<UUID, Double> manualByParameterId) {
        if (params.isEmpty()) {
            return List.of();
        }
        List<UUID> linkedIds =
                params.stream().map(LogbookParameter::getLinkedTagId).filter(id -> id != null).distinct().toList();
        var activeById = linkedTelemetryService.resolveActiveTags(linkedIds);
        var snapshots = linkedTelemetryService.snapshotsForScope(siteId, lineId);
        return params.stream()
                .map(param -> {
                    ActiveTagInfo tag =
                            param.getLinkedTagId() == null ? null : activeById.get(param.getLinkedTagId());
                    LinkedTelemetryView live = linkedTelemetryService.resolve(
                            param.getLinkedTagId(),
                            param.getDiscrepancyDelta(),
                            manualByParameterId.get(param.getId()),
                            activeById,
                            snapshots);
                    return new LogbookParameterResponse(
                            param.getId(),
                            param.getEquipmentId(),
                            param.getName(),
                            param.getUnit(),
                            param.getMinValue(),
                            param.getMaxValue(),
                            param.isActive(),
                            param.getLinkedTagId(),
                            tag == null ? null : tag.tagCode(),
                            param.getDiscrepancyDelta(),
                            live);
                })
                .toList();
    }

    void applyLinkedTag(LogbookParameter parameter, LogbookEquipment equipment, UUID tagId) {
        ActiveTagInfo tag = activeTagLookup
                .findActiveTag(tagId)
                .orElseThrow(() -> {
                    Optional<TagScopeInfo> scope = scopeLookup.findTag(tagId);
                    if (scope.isEmpty()) {
                        return new LogbookException(
                                LogbookErrorCode.LINKED_TAG_NOT_FOUND,
                                "Linked tag not found",
                                HttpStatus.NOT_FOUND);
                    }
                    return new LogbookException(
                            LogbookErrorCode.LINKED_TAG_NOT_ACTIVE,
                            "Linked tag is not ACTIVE for site, line, and tag",
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            List.of(new com.factory.central.logbook.domain.LogbookErrorResponse.FieldErrorDetail(
                                    "linkedTagId", "tag, line, and site must all be ACTIVE")));
                });
        if (!tag.siteId().equals(equipment.getSiteId()) || !tag.lineId().equals(equipment.getLineId())) {
            throw new LogbookException(
                    LogbookErrorCode.LINKED_TAG_SCOPE_MISMATCH,
                    "Linked tag must belong to the same site and line as equipment",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new com.factory.central.logbook.domain.LogbookErrorResponse.FieldErrorDetail(
                            "linkedTagId", "tag site/line must match equipment")));
        }
        parameter.setLinkedTagId(tagId);
    }

    private String qrUrl(UUID qrToken) {
        String base = properties.getPublicBaseUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/round/scan/" + qrToken;
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Request validation failed",
                    HttpStatus.BAD_REQUEST,
                    List.of(new com.factory.central.logbook.domain.LogbookErrorResponse.FieldErrorDetail(
                            field, "must not be blank")));
        }
        return value.trim();
    }

    static void assertBounds(Double min, Double max) {
        if (min != null && !Double.isFinite(min)) {
            throw boundsError();
        }
        if (max != null && !Double.isFinite(max)) {
            throw boundsError();
        }
        if (min != null && max != null && min >= max) {
            throw boundsError();
        }
    }

    private static LogbookException boundsError() {
        return new LogbookException(
                LogbookErrorCode.PARAMETER_BOUNDS_INVALID,
                "Parameter bounds are invalid",
                HttpStatus.UNPROCESSABLE_ENTITY,
                List.of(new com.factory.central.logbook.domain.LogbookErrorResponse.FieldErrorDetail(
                        "minValue", "min_value must be strictly less than max_value")));
    }

    static LogbookException discrepancyDeltaError() {
        return new LogbookException(
                LogbookErrorCode.DISCREPANCY_DELTA_INVALID,
                "discrepancy_delta must be a finite number greater than zero",
                HttpStatus.UNPROCESSABLE_ENTITY,
                List.of(new com.factory.central.logbook.domain.LogbookErrorResponse.FieldErrorDetail(
                        "discrepancyDelta", "must be finite and greater than zero")));
    }

    private LogbookException notFoundEquipment() {
        return new LogbookException(
                LogbookErrorCode.EQUIPMENT_NOT_FOUND, "Logbook equipment not found", HttpStatus.NOT_FOUND);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}