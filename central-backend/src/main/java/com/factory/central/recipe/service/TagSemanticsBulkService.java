package com.factory.central.recipe.service;

import com.factory.central.logbook.LogbookEquipmentLookup;
import com.factory.central.recipe.RecipeProperties;
import com.factory.central.recipe.domain.ControlEffect;
import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.factory.central.recipe.domain.SignalRole;
import com.factory.central.recipe.domain.TagProcessSemantics;
import com.factory.central.recipe.persistence.TagProcessSemanticsJdbcRepository;
import com.factory.central.recipe.service.TagSemanticsCsvCodec.ExportRow;
import com.factory.central.recipe.service.TagSemanticsCsvCodec.ParsedRow;
import com.factory.central.recipe.web.dto.ProcessContextDtos;
import com.factory.central.recipe.web.dto.ProcessContextDtos.ControlEffectDto;
import com.factory.central.recipe.web.dto.ProcessContextDtos.TagSemanticsImportResponse;
import com.factory.central.recipe.web.dto.ProcessContextDtos.TagSemanticsImportRowError;
import com.factory.central.recipe.web.dto.ProcessContextDtos.TagSemanticsImportRowRequest;
import com.factory.central.recipe.web.dto.ProcessContextDtos.TagSemanticsImportRowResult;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.registry.RegistryScopeLookup.LineTagInfo;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TagSemanticsBulkService {

    private final TagSemanticsCsvCodec csvCodec;
    private final TagProcessSemanticsJdbcRepository semanticsRepository;
    private final ProcessContextService contextService;
    private final RegistryScopeLookup scopeLookup;
    private final LogbookEquipmentLookup equipmentLookup;
    private final RecipeProperties properties;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public TagSemanticsBulkService(
            TagSemanticsCsvCodec csvCodec,
            TagProcessSemanticsJdbcRepository semanticsRepository,
            ProcessContextService contextService,
            RegistryScopeLookup scopeLookup,
            LogbookEquipmentLookup equipmentLookup,
            RecipeProperties properties,
            ObjectMapper objectMapper,
            Clock clock) {
        this.csvCodec = csvCodec;
        this.semanticsRepository = semanticsRepository;
        this.contextService = contextService;
        this.scopeLookup = scopeLookup;
        this.equipmentLookup = equipmentLookup;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void assertUploadSize(long bytes) {
        if (bytes > properties.getSemantics().getMaxUploadBytes()) {
            throw new RecipeException(
                    RecipeErrorCode.SEMANTICS_IMPORT_TOO_LARGE,
                    "Semantics import exceeds max upload size",
                    HttpStatus.PAYLOAD_TOO_LARGE);
        }
    }

    @Transactional
    public TagSemanticsImportResponse importRows(
            String siteId, String lineId, List<TagSemanticsImportRowRequest> rows, String actorId) {
        if (scopeLookup.findLine(siteId, lineId).isEmpty()) {
            throw new RecipeException(RecipeErrorCode.LINE_NOT_FOUND, "Line not found", HttpStatus.NOT_FOUND);
        }
        if (rows.size() > properties.getSemantics().getMaxRows()) {
            throw new RecipeException(
                    RecipeErrorCode.SEMANTICS_IMPORT_ROW_LIMIT_EXCEEDED,
                    "Semantics import exceeds max rows",
                    HttpStatus.BAD_REQUEST);
        }
        List<TagSemanticsImportRowResult> results = new ArrayList<>();
        int created = 0;
        int updated = 0;
        int failed = 0;
        for (int i = 0; i < rows.size(); i++) {
            TagSemanticsImportRowResult rowResult = upsertRow(i, null, siteId, lineId, rows.get(i), actorId);
            results.add(rowResult);
            if (rowResult.outcome() == ProcessContextDtos.TagSemanticsImportOutcome.CREATED) {
                created++;
            } else if (rowResult.outcome() == ProcessContextDtos.TagSemanticsImportOutcome.UPDATED) {
                updated++;
            } else {
                failed++;
            }
        }
        return new TagSemanticsImportResponse(rows.size(), created, updated, failed, results);
    }

    public TagSemanticsImportResponse importCsv(String siteId, String lineId, byte[] body, String actorId) {
        assertUploadSize(body.length);
        List<ParsedRow> parsed = csvCodec.parse(new String(body, StandardCharsets.UTF_8));
        if (parsed.size() > properties.getSemantics().getMaxRows()) {
            throw new RecipeException(
                    RecipeErrorCode.SEMANTICS_IMPORT_ROW_LIMIT_EXCEEDED,
                    "Semantics import exceeds max rows",
                    HttpStatus.BAD_REQUEST);
        }
        List<TagSemanticsImportRowRequest> rows = parsed.stream().map(ParsedRow::request).toList();
        TagSemanticsImportResponse response = importRows(siteId, lineId, rows, actorId);
        List<TagSemanticsImportRowResult> withLines = new ArrayList<>();
        for (int i = 0; i < response.rows().size(); i++) {
            TagSemanticsImportRowResult r = response.rows().get(i);
            withLines.add(new TagSemanticsImportRowResult(
                    r.index(),
                    parsed.get(i).sourceLine(),
                    r.tagCode(),
                    r.outcome(),
                    r.tagId(),
                    r.errors()));
        }
        return new TagSemanticsImportResponse(
                response.received(), response.created(), response.updated(), response.failed(), withLines);
    }

    public TagSemanticsImportResponse importJson(String siteId, String lineId, byte[] body, String actorId)
            throws IOException {
        assertUploadSize(body.length);
        JsonNode root = objectMapper.readTree(body);
        List<TagSemanticsImportRowRequest> rows;
        if (root.isArray()) {
            rows = objectMapper.convertValue(root, new TypeReference<>() {});
        } else if (root.has("items") && root.get("items").isArray()) {
            rows = objectMapper.convertValue(root.get("items"), new TypeReference<>() {});
        } else {
            throw new RecipeException(
                    RecipeErrorCode.VALIDATION_FAILED, "Import JSON must be an array or {items:[]}", HttpStatus.BAD_REQUEST);
        }
        return importRows(siteId, lineId, rows, actorId);
    }

    @Transactional(readOnly = true)
    public byte[] exportCsv(String siteId, String lineId) throws IOException {
        return csvCodec.exportCsv(exportRows(siteId, lineId));
    }

    @Transactional(readOnly = true)
    public List<ProcessContextDtos.TagProcessSemanticsResponse> exportJson(String siteId, String lineId) {
        return contextService.listSemantics(siteId, lineId);
    }

    private List<ExportRow> exportRows(String siteId, String lineId) {
        return semanticsRepository.listByLine(siteId, lineId).stream()
                .map(row -> {
                    String businessId = row.equipmentId() == null
                            ? ""
                            : equipmentLookup
                                    .findById(row.equipmentId())
                                    .map(e -> e.businessId())
                                    .orElse("");
                    String effectsJson;
                    try {
                        effectsJson = objectMapper.writeValueAsString(row.controlEffects());
                    } catch (Exception ex) {
                        effectsJson = "[]";
                    }
                    return new ExportRow(
                            row.tagCode(),
                            businessId,
                            row.equipmentId() == null ? "" : row.equipmentId().toString(),
                            row.equipmentLabel() == null ? "" : row.equipmentLabel(),
                            row.signalRole().name(),
                            effectsJson,
                            row.operatingNotes() == null ? "" : row.operatingNotes());
                })
                .toList();
    }

    private TagSemanticsImportRowResult upsertRow(
            int index,
            Integer sourceLine,
            String siteId,
            String lineId,
            TagSemanticsImportRowRequest row,
            String actorId) {
        List<TagSemanticsImportRowError> errors = new ArrayList<>();
        if (row.tagCode() == null || row.tagCode().isBlank()) {
            errors.add(new TagSemanticsImportRowError("tagCode", RecipeErrorCode.VALIDATION_FAILED, "tagCode required"));
            return failed(index, sourceLine, row.tagCode(), errors);
        }
        Optional<LineTagInfo> tag = scopeLookup.findLineTagByCode(siteId, lineId, row.tagCode().trim());
        if (tag.isEmpty()) {
            errors.add(new TagSemanticsImportRowError("tagCode", RecipeErrorCode.TAG_NOT_FOUND, "Tag not found on line"));
            return failed(index, sourceLine, row.tagCode(), errors);
        }
        SignalRole role;
        try {
            role = SignalRole.valueOf(row.signalRole().trim().toUpperCase());
        } catch (Exception ex) {
            errors.add(new TagSemanticsImportRowError("signalRole", RecipeErrorCode.VALIDATION_FAILED, "Invalid signal role"));
            return failed(index, sourceLine, row.tagCode(), errors);
        }
        List<String> errCodes = new ArrayList<>();
        UUID equipmentId = contextService.resolveEquipment(
                siteId, lineId, row.equipmentId(), row.equipmentBusinessId(), errCodes);
        if (!errCodes.isEmpty()) {
            errors.add(new TagSemanticsImportRowError(
                    "equipmentId", errCodes.getFirst(), "Equipment scope mismatch"));
            return failed(index, sourceLine, row.tagCode(), errors);
        }
        List<ControlEffectDto> effectDtos = row.controlEffects() == null ? List.of() : row.controlEffects();
        List<ControlEffect> effects;
        try {
            effects = contextService.validateEffects(siteId, lineId, effectDtos);
        } catch (RecipeException ex) {
            errors.add(new TagSemanticsImportRowError("controlEffects", ex.getCode(), ex.getMessage()));
            return failed(index, sourceLine, row.tagCode(), errors);
        }
        LineTagInfo lineTag = tag.get();
        boolean existed = semanticsRepository.findByTagId(lineTag.id()).isPresent();
        Instant now = clock.instant();
        TagProcessSemantics entity = new TagProcessSemantics(
                lineTag.id(),
                siteId,
                lineId,
                lineTag.tagCode(),
                equipmentId,
                row.equipmentLabel(),
                role,
                effects,
                row.operatingNotes(),
                actorId,
                now);
        semanticsRepository.upsert(entity);
        return new TagSemanticsImportRowResult(
                index,
                sourceLine,
                row.tagCode(),
                existed
                        ? ProcessContextDtos.TagSemanticsImportOutcome.UPDATED
                        : ProcessContextDtos.TagSemanticsImportOutcome.CREATED,
                lineTag.id(),
                List.of());
    }

    private static TagSemanticsImportRowResult failed(
            int index, Integer sourceLine, String tagCode, List<TagSemanticsImportRowError> errors) {
        return new TagSemanticsImportRowResult(
                index,
                sourceLine,
                tagCode,
                ProcessContextDtos.TagSemanticsImportOutcome.FAILED,
                null,
                errors);
    }
}