package com.factory.central.report.service;

import com.factory.central.registry.ActiveTagLookup;
import com.factory.central.registry.ActiveTagLookup.ActiveTagInfo;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.report.ReportIdGenerator;
import com.factory.central.report.ReportProperties;
import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import com.factory.central.report.persistence.ReportJdbcRepository;
import com.factory.central.report.persistence.ReportJdbcRepository.ReportFormatRow;
import com.factory.central.report.persistence.ReportJdbcRepository.ReportVersionRow;
import com.factory.central.report.persistence.ReportJdbcRepository.ReportVersionSummaryRow;
import com.factory.central.report.web.dto.ReportWebDtos.AggregationMode;
import com.factory.central.report.web.dto.ReportWebDtos.ColumnSource;
import com.factory.central.report.web.dto.ReportWebDtos.CombinedLayout;
import com.factory.central.report.web.dto.ReportWebDtos.FormatColumn;
import com.factory.central.report.web.dto.ReportWebDtos.FormatConfig;
import com.factory.central.report.web.dto.ReportWebDtos.FormatVersionSummaryResponse;
import com.factory.central.report.web.dto.ReportWebDtos.PageLayout;
import com.factory.central.report.web.dto.ReportWebDtos.PageOrientation;
import com.factory.central.report.web.dto.ReportWebDtos.PaperSize;
import com.factory.central.report.web.dto.ReportWebDtos.ReportDraftCreateRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ReportDraftUpdateRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ReportPublishRequest;
import com.factory.central.report.web.dto.ReportWebDtos.ReportScope;
import com.factory.central.report.web.dto.ReportWebDtos.ReportVersionResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportFormatService {

    private final ReportJdbcRepository repository;
    private final ActiveTagLookup activeTagLookup;
    private final RegistryScopeLookup scopeLookup;
    private final ReportIdGenerator idGenerator;
    private final ReportFormatJson formatJson;
    private final ReportProperties properties;
    private final Clock clock;

    public ReportFormatService(
            ReportJdbcRepository repository,
            ActiveTagLookup activeTagLookup,
            RegistryScopeLookup scopeLookup,
            ReportIdGenerator idGenerator,
            ReportFormatJson formatJson,
            ReportProperties properties,
            Clock clock) {
        this.repository = repository;
        this.activeTagLookup = activeTagLookup;
        this.scopeLookup = scopeLookup;
        this.idGenerator = idGenerator;
        this.formatJson = formatJson;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public ReportVersionResponse createDraft(ReportDraftCreateRequest request, String actorId) {
        ReportScope scope = ReportScopeParser.parseRequestedScope(request.reportScope());
        requireSite(request.siteId());
        requireLine(request.siteId(), request.lineId());
        Instant now = clock.instant();
        UUID formatId = repository.upsertFormatLock(request.siteId(), request.lineId(), scope.name(), now);
        if (repository.draftExists(formatId)) {
            throw new ReportException(ReportErrorCode.DRAFT_EXISTS, "Draft already exists", HttpStatus.CONFLICT);
        }
        FormatConfig config = seedConfig(request.siteId(), request.lineId(), scope);
        UUID versionId = idGenerator.newId();
        repository.insertVersion(new ReportVersionRow(
                versionId,
                formatId,
                repository.nextVersionNumber(formatId),
                "DRAFT",
                1,
                null,
                null,
                null,
                defaultCaption(),
                formatJson.write(config),
                null,
                actorId,
                now,
                null,
                null));
        return toResponse(requireVersion(versionId, formatId), requireFormat(formatId));
    }

    @Transactional
    public ReportVersionResponse updateDraft(UUID formatId, UUID versionId, ReportDraftUpdateRequest request) {
        repository.lockFormat(formatId);
        ReportVersionRow current = lockDraft(versionId, formatId);
        String docNo = request.docNo() == null || request.docNo().isBlank() ? null : request.docNo().trim();
        String caption = request.captionTemplate() == null || request.captionTemplate().isBlank()
                ? defaultCaption()
                : request.captionTemplate().trim();
        ReportFormatRow format = requireFormat(formatId);
        validateFormatPayload(format, request.formatConfig(), formatJson.write(request.formatConfig()).getBytes(StandardCharsets.UTF_8).length);
        int nextRev = current.draftRevision() + 1;
        if (current.draftRevision() != request.expectedDraftRevision()) {
            throw conflict();
        }
        int updated = repository.updateDraft(new ReportVersionRow(
                versionId,
                formatId,
                current.versionNumber(),
                "DRAFT",
                nextRev,
                null,
                docNo,
                request.effectiveDate(),
                caption,
                formatJson.write(request.formatConfig()),
                null,
                current.createdBy(),
                current.createdAt(),
                null,
                null));
        if (updated != 1) {
            throw conflict();
        }
        return toResponse(requireVersion(versionId, formatId), format);
    }

    @Transactional
    public ReportVersionResponse createDraftFrom(UUID formatId, UUID sourceVersionId, String actorId) {
        repository.lockFormat(formatId);
        if (repository.draftExists(formatId)) {
            throw new ReportException(ReportErrorCode.DRAFT_EXISTS, "Draft already exists", HttpStatus.CONFLICT);
        }
        ReportVersionRow source = repository
                .lockVersion(sourceVersionId, formatId)
                .orElseThrow(this::notFoundVersion);
        if (!"PUBLISHED".equals(source.status()) && !"ARCHIVED".equals(source.status())) {
            throw new ReportException(ReportErrorCode.VERSION_NOT_DRAFT, "Not a published version", HttpStatus.CONFLICT);
        }
        Instant now = clock.instant();
        UUID versionId = idGenerator.newId();
        repository.insertVersion(new ReportVersionRow(
                versionId,
                formatId,
                repository.nextVersionNumber(formatId),
                "DRAFT",
                1,
                null,
                source.docNo(),
                source.effectiveDate(),
                source.captionTemplate(),
                source.formatConfigJson(),
                null,
                actorId,
                now,
                null,
                null));
        return toResponse(requireVersion(versionId, formatId), requireFormat(formatId));
    }

    @Transactional
    public void deleteDraft(UUID formatId, UUID versionId) {
        repository.lockFormat(formatId);
        ReportVersionRow row = lockDraft(versionId, formatId);
        if (!"DRAFT".equals(row.status())) {
            throw new ReportException(ReportErrorCode.VERSION_NOT_DRAFT, "Not a draft", HttpStatus.CONFLICT);
        }
        if (repository.deleteDraft(versionId, formatId) != 1) {
            throw new ReportException(ReportErrorCode.VERSION_NOT_DRAFT, "Not a draft", HttpStatus.CONFLICT);
        }
    }

    @Transactional
    public ReportVersionResponse publish(UUID formatId, UUID versionId, ReportPublishRequest request, String actorId) {
        repository.lockFormat(formatId);
        ReportVersionRow current = repository
                .lockVersion(versionId, formatId)
                .orElseThrow(() -> notFoundVersion());
        if ("PUBLISHED".equals(current.status())) {
            throw publishConflict();
        }
        if (!"DRAFT".equals(current.status())) {
            throw new ReportException(ReportErrorCode.VERSION_NOT_DRAFT, "Not a draft", HttpStatus.CONFLICT);
        }
        if (current.draftRevision() != request.expectedDraftRevision()) {
            throw conflict();
        }
        ReportFormatRow format = requireFormat(formatId);
        FormatConfig config = formatJson.read(current.formatConfigJson());
        validateFormatPayload(format, config, current.formatConfigJson().getBytes(StandardCharsets.UTF_8).length);
        String hash = sha256(current.formatConfigJson());
        try {
            repository.archivePublished(formatId);
            int rows = repository.publishDraft(
                    versionId,
                    formatId,
                    request.expectedDraftRevision(),
                    repository.nextRevNo(formatId),
                    request.docNo().trim(),
                    request.effectiveDate(),
                    hash,
                    actorId,
                    clock.instant());
            if (rows != 1) {
                throw publishConflict();
            }
        } catch (DataIntegrityViolationException ex) {
            throw publishConflict();
        }
        return toResponse(requireVersion(versionId, formatId), format);
    }

    @Transactional(readOnly = true)
    public ReportVersionResponse getVersion(UUID formatId, UUID versionId) {
        ReportFormatRow format = requireFormat(formatId);
        return toResponse(requireVersion(versionId, formatId), format);
    }

    @Transactional(readOnly = true)
    public List<FormatVersionSummaryResponse> listSummaries(String siteId, String lineId) {
        return repository.listVersions(siteId, lineId).stream()
                .map(this::toSummary)
                .toList();
    }

    private FormatVersionSummaryResponse toSummary(ReportVersionSummaryRow row) {
        return new FormatVersionSummaryResponse(
                row.formatId(),
                row.versionId(),
                ReportScope.valueOf(row.reportScope()),
                row.status(),
                row.revNo(),
                row.versionNumber());
    }

    private FormatConfig seedConfig(String siteId, String lineId, ReportScope scope) {
        List<FormatColumn> columns = new ArrayList<>();
        int order = 0;
        for (ActiveTagInfo tag : activeTagLookup.listActiveTags(siteId, lineId)) {
            if (order >= properties.getMaxColumns()) {
                break;
            }
            columns.add(new FormatColumn(
                    ColumnSource.REGISTERED,
                    tag.tagCode(),
                    null,
                    tag.tagCode(),
                    tag.unit(),
                    tag.minValue(),
                    tag.maxValue(),
                    true,
                    order++));
        }
        return new FormatConfig(
                1,
                true,
                true,
                true,
                scope,
                "AUTO",
                AggregationMode.LAST_IN_BUCKET,
                CombinedLayout.SECTIONS,
                new PageLayout(PageOrientation.LANDSCAPE, PaperSize.A4),
                "",
                columns);
    }

    private void validateFormatPayload(ReportFormatRow format, FormatConfig config, int jsonBytes) {
        if (config.schemaVersion() != 1) {
            throw formatInvalid();
        }
        if (jsonBytes > 65_536) {
            throw formatInvalid();
        }
        if (config.columns() == null || config.columns().size() > properties.getMaxColumns()) {
            throw columnCap();
        }
        if (config.defaultReportScope() != ReportScope.valueOf(format.reportScope())) {
            throw formatInvalid();
        }
        if (!format.reportScope().equals("REGISTERED_ONLY")) {
            throw scopeMismatch();
        }
        for (FormatColumn col : config.columns()) {
            if (col.order() < 0 || col.order() > 63) {
                throw formatInvalid();
            }
            if (col.source() == ColumnSource.MANUAL_CATALOG) {
                throw formatInvalid();
            }
        }
    }

    private ReportVersionRow lockDraft(UUID versionId, UUID formatId) {
        ReportVersionRow row = repository
                .lockVersion(versionId, formatId)
                .orElseThrow(this::notFoundVersion);
        if (!"DRAFT".equals(row.status())) {
            throw new ReportException(ReportErrorCode.VERSION_IMMUTABLE, "Version immutable", HttpStatus.CONFLICT);
        }
        return row;
    }

    private ReportFormatRow requireFormat(UUID formatId) {
        return repository.findFormat(formatId).orElseThrow(() -> new ReportException(
                ReportErrorCode.FORMAT_NOT_FOUND, "Format not found", HttpStatus.NOT_FOUND));
    }

    private ReportVersionRow requireVersion(UUID versionId, UUID formatId) {
        return repository.findVersion(versionId, formatId).orElseThrow(this::notFoundVersion);
    }

    private ReportVersionResponse toResponse(ReportVersionRow row, ReportFormatRow format) {
        return new ReportVersionResponse(
                row.id(),
                row.formatId(),
                format.siteId(),
                format.lineId(),
                ReportScope.valueOf(format.reportScope()),
                row.versionNumber(),
                row.status(),
                row.draftRevision(),
                row.revNo(),
                row.docNo(),
                row.effectiveDate(),
                row.captionTemplate(),
                formatJson.read(row.formatConfigJson()),
                row.configHash(),
                row.createdBy(),
                row.createdAt(),
                row.publishedBy(),
                row.publishedAt());
    }

    private void requireSite(String siteId) {
        scopeLookup
                .findSite(siteId)
                .orElseThrow(() -> new ReportException(ReportErrorCode.SITE_NOT_FOUND, "Site not found", HttpStatus.NOT_FOUND));
    }

    private void requireLine(String siteId, String lineId) {
        scopeLookup
                .findLine(siteId, lineId)
                .orElseThrow(() -> new ReportException(ReportErrorCode.LINE_NOT_FOUND, "Line not found", HttpStatus.NOT_FOUND));
    }

    private static String defaultCaption() {
        return "{areaName} — {reportScopeLabel}";
    }

    private static String sha256(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private ReportException notFoundVersion() {
        return new ReportException(ReportErrorCode.VERSION_NOT_FOUND, "Version not found", HttpStatus.NOT_FOUND);
    }

    private ReportException conflict() {
        return new ReportException(ReportErrorCode.VERSION_CONFLICT, "Draft revision conflict", HttpStatus.CONFLICT);
    }

    private ReportException publishConflict() {
        return new ReportException(ReportErrorCode.PUBLISH_CONFLICT, "Publish conflict", HttpStatus.CONFLICT);
    }

    private ReportException formatInvalid() {
        return new ReportException(ReportErrorCode.FORMAT_INVALID, "Invalid format", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    private ReportException scopeMismatch() {
        return new ReportException(
                ReportErrorCode.SCOPE_MISMATCH, "Only REGISTERED_ONLY report scope is supported", HttpStatus.UNPROCESSABLE_ENTITY);
    }

    private ReportException columnCap() {
        return new ReportException(
                ReportErrorCode.COLUMN_CAP_EXCEEDED, "Too many columns", HttpStatus.UNPROCESSABLE_ENTITY);
    }
}