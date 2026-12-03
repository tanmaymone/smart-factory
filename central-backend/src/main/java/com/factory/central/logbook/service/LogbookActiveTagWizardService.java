package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookArea;
import com.factory.central.logbook.domain.LogbookEquipment;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.domain.LogbookParameter;
import com.factory.central.logbook.persistence.LogbookAreaRepository;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.logbook.persistence.LogbookParameterRepository;
import com.factory.central.logbook.web.dto.LogbookActiveTagDtos.CreateParametersFromActiveTagsRequest;
import com.factory.central.logbook.web.dto.LogbookActiveTagDtos.CreateParametersFromActiveTagsRequest.ActiveTagParameterSpec;
import com.factory.central.logbook.web.dto.LogbookActiveTagDtos.CreateParametersFromActiveTagsResponse;
import com.factory.central.logbook.web.dto.LogbookActiveTagDtos.EligibleActiveTagResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.LogbookParameterResponse;
import com.factory.central.registry.ActiveTagLookup;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.RegistryScopeLookup;
import com.github.f4b6a3.uuid.UuidCreator;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookActiveTagWizardService {

    private final LogbookAreaRepository areaRepository;
    private final LogbookEquipmentRepository equipmentRepository;
    private final LogbookParameterRepository parameterRepository;
    private final RegistryScopeLookup scopeLookup;
    private final RegistryLivenessService livenessService;
    private final ActiveTagLookup activeTagLookup;
    private final LogbookCatalogService catalogService;
    private final LogbookAuditService auditService;
    private final LogbookIdGenerator idGenerator;
    private final LogbookProperties properties;
    private final Clock clock;

    public LogbookActiveTagWizardService(
            LogbookAreaRepository areaRepository,
            LogbookEquipmentRepository equipmentRepository,
            LogbookParameterRepository parameterRepository,
            RegistryScopeLookup scopeLookup,
            RegistryLivenessService livenessService,
            ActiveTagLookup activeTagLookup,
            LogbookCatalogService catalogService,
            LogbookAuditService auditService,
            LogbookIdGenerator idGenerator,
            LogbookProperties properties,
            Clock clock) {
        this.areaRepository = areaRepository;
        this.equipmentRepository = equipmentRepository;
        this.parameterRepository = parameterRepository;
        this.scopeLookup = scopeLookup;
        this.livenessService = livenessService;
        this.activeTagLookup = activeTagLookup;
        this.catalogService = catalogService;
        this.auditService = auditService;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<EligibleActiveTagResponse> listEligibleActiveTags(String siteId, String lineId) {
        String normalizedSite = requireNonBlank(siteId, "siteId");
        String normalizedLine = requireNonBlank(lineId, "lineId");
        assertLineActive(normalizedSite, normalizedLine);
        Map<UUID, Long> linkedCounts = loadLinkedCounts(normalizedSite, normalizedLine);
        return activeTagLookup.listActiveTags(normalizedSite, normalizedLine).stream()
                .map(tag -> new EligibleActiveTagResponse(
                        tag.id(),
                        tag.siteId(),
                        tag.lineId(),
                        tag.tagCode(),
                        tag.description(),
                        tag.dataType(),
                        tag.unit(),
                        tag.minValue(),
                        tag.maxValue(),
                        tag.writable(),
                        tag.tagCode(),
                        linkedCounts.getOrDefault(tag.id(), 0L).intValue()))
                .toList();
    }

    @Transactional
    public CreateParametersFromActiveTagsResponse createFromActiveTags(CreateParametersFromActiveTagsRequest request) {
        String siteId = requireNonBlank(request.siteId(), "siteId");
        String lineId = requireNonBlank(request.lineId(), "lineId");
        assertLineActive(siteId, lineId);
        if (request.equipmentId() == null
                && (request.equipmentBusinessId() == null || request.equipmentBusinessId().isBlank())) {
            throw validation("equipmentId", "equipmentId or equipmentBusinessId is required");
        }
        Instant now = clock.instant();
        EquipmentResolve resolved = resolveEquipment(request, siteId, lineId, now);
        LogbookEquipment equipment = resolved.equipment();
        boolean equipmentCreated = resolved.created();

        List<UUID> tagIds = request.items().stream().map(ActiveTagParameterSpec::tagId).toList();
        Map<UUID, ActiveTagInfo> tags = activeTagLookup.findActiveTagsByIds(tagIds);
        int created = 0;
        int updated = 0;
        for (ActiveTagParameterSpec item : request.items()) {
            if (item.tagId() == null) {
                throw validation("items.tagId", "tagId is required");
            }
            ActiveTagInfo tag = tags.get(item.tagId());
            if (tag == null || !tag.siteId().equals(siteId) || !tag.lineId().equals(lineId)) {
                throw new LogbookException(
                        LogbookErrorCode.LINKED_TAG_NOT_ACTIVE,
                        "All tags must be ACTIVE on the requested site and line",
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
            String paramName = item.parameterName() == null || item.parameterName().isBlank()
                    ? tag.tagCode()
                    : item.parameterName().trim();
            String unit = item.unit() == null || item.unit().isBlank() ? tag.unit() : item.unit().trim();
            Double min = item.minValue() != null ? item.minValue() : tag.minValue();
            Double max = item.maxValue() != null ? item.maxValue() : tag.maxValue();
            LogbookCatalogService.assertBounds(min, max);
            if (item.discrepancyDelta() != null) {
                Double delta = item.discrepancyDelta();
                if (!Double.isFinite(delta) || delta <= 0) {
                    throw LogbookCatalogService.discrepancyDeltaError();
                }
            }
            Optional<LogbookParameter> existing = parameterRepository.findByEquipmentIdAndName(equipment.getId(), paramName);
            LogbookParameter param;
            if (existing.isPresent()) {
                param = existing.get();
                param.setUnit(blankToNull(unit));
                param.setMinValue(min);
                param.setMaxValue(max);
                if (item.discrepancyDelta() != null) {
                    param.setDiscrepancyDelta(item.discrepancyDelta());
                }
                catalogService.applyLinkedTag(param, equipment, item.tagId());
                param.setActive(true);
                param.touch(now);
                parameterRepository.save(param);
                updated++;
            } else {
                param = new LogbookParameter(
                        idGenerator.newId(), equipment.getId(), paramName, blankToNull(unit), min, max, now);
                if (item.discrepancyDelta() != null) {
                    param.setDiscrepancyDelta(item.discrepancyDelta());
                }
                catalogService.applyLinkedTag(param, equipment, item.tagId());
                parameterRepository.save(param);
                created++;
            }
        }
        List<LogbookParameter> savedParams =
                parameterRepository.findByEquipmentIdOrderByNameAsc(equipment.getId());
        List<LogbookParameterResponse> responses =
                catalogService.enrichParameterResponses(siteId, lineId, savedParams, Map.of());
        auditService.recordCurrentActor(
                "parameter",
                created > 0 ? "CREATED" : "UPDATED",
                siteId,
                lineId,
                equipment.getId().toString(),
                "Created parameters from ACTIVE tags",
                Map.of(
                        "parametersCreated", created,
                        "parametersUpdated", updated,
                        "equipmentId", equipment.getId().toString()));
        String areaName = resolveAreaName(equipment.getAreaId());
        return new CreateParametersFromActiveTagsResponse(
                equipment.getId(),
                siteId,
                lineId,
                equipment.getBusinessId(),
                areaName,
                equipment.getQrToken(),
                qrUrl(equipment.getQrToken()),
                equipmentCreated,
                created,
                updated,
                responses);
    }

    private EquipmentResolve resolveEquipment(
            CreateParametersFromActiveTagsRequest request, String siteId, String lineId, Instant now) {
        if (request.equipmentId() != null) {
            LogbookEquipment equipment = equipmentRepository
                    .findById(request.equipmentId())
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.EQUIPMENT_NOT_FOUND,
                            "Logbook equipment not found",
                            HttpStatus.NOT_FOUND));
            if (!equipment.getSiteId().equals(siteId) || !equipment.getLineId().equals(lineId)) {
                throw new LogbookException(
                        LogbookErrorCode.EQUIPMENT_SCOPE_MISMATCH,
                        "Equipment does not belong to the requested site and line",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(
                                "equipmentId", "siteId and lineId must match equipment scope")));
            }
            if (request.areaName() != null && !request.areaName().isBlank()) {
                LogbookArea area = upsertArea(siteId, lineId, request.areaName().trim(), now);
                equipment.setAreaId(area.getId());
                equipment.touch(now);
                equipmentRepository.save(equipment);
            }
            return new EquipmentResolve(equipment, false);
        }
        String businessId = request.equipmentBusinessId().trim();
        Optional<LogbookEquipment> existing =
                equipmentRepository.findBySiteIdAndLineIdAndBusinessId(siteId, lineId, businessId);
        UUID areaId = null;
        if (request.areaName() != null && !request.areaName().isBlank()) {
            areaId = upsertArea(siteId, lineId, request.areaName().trim(), now).getId();
        }
        if (existing.isPresent()) {
            LogbookEquipment equipment = existing.get();
            if (areaId != null) {
                equipment.setAreaId(areaId);
                equipment.touch(now);
                equipmentRepository.save(equipment);
            }
            return new EquipmentResolve(equipment, false);
        }
        LogbookEquipment created = new LogbookEquipment(
                idGenerator.newId(), siteId, lineId, areaId, businessId, UuidCreator.getTimeOrderedEpoch(), now);
        equipmentRepository.save(created);
        return new EquipmentResolve(created, true);
    }

    private record EquipmentResolve(LogbookEquipment equipment, boolean created) {}

    private LogbookArea upsertArea(String siteId, String lineId, String areaName, Instant now) {
        return areaRepository
                .findBySiteIdAndLineIdAndName(siteId, lineId, areaName)
                .orElseGet(() -> areaRepository.save(new LogbookArea(idGenerator.newId(), siteId, lineId, areaName, now)));
    }

    private Map<UUID, Long> loadLinkedCounts(String siteId, String lineId) {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : parameterRepository.countLinkedTagsOnLine(siteId, lineId)) {
            counts.put((UUID) row[0], (Long) row[1]);
        }
        return counts;
    }

    private void assertLineActive(String siteId, String lineId) {
        scopeLookup
                .findLine(siteId, lineId)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.LINE_NOT_FOUND,
                        "Line not found: " + siteId + "/" + lineId,
                        HttpStatus.NOT_FOUND));
        if (!livenessService.isLineLive(siteId, lineId)) {
            throw new LogbookException(
                    LogbookErrorCode.LINE_NOT_ACTIVE,
                    "Site and line must be ACTIVE for logbook admin",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    private String resolveAreaName(UUID areaId) {
        if (areaId == null) {
            return null;
        }
        return areaRepository.findById(areaId).map(LogbookArea::getName).orElse(null);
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
            throw validation(field, "must not be blank");
        }
        return value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static LogbookException validation(String field, String message) {
        return new LogbookException(
                LogbookErrorCode.VALIDATION_FAILED,
                "Request validation failed",
                HttpStatus.BAD_REQUEST,
                List.of(new LogbookErrorResponse.FieldErrorDetail(field, message)));
    }
}