package com.factory.central.report.service;

import com.factory.central.logbook.read.AreaReportReadPort;
import com.factory.central.logbook.read.AreaReportReadPort.AreaRef;
import com.factory.central.registry.RegistryScopeLookup;
import com.factory.central.report.ReportProperties;
import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import com.factory.central.report.export.ReportCsvExporter;
import com.factory.central.report.export.ReportExportData;
import com.factory.central.report.export.ReportPdfExporter;
import com.factory.central.report.export.ReportXlsxExporter;
import com.factory.central.report.persistence.ReportJdbcRepository;
import com.factory.central.report.persistence.ReportJdbcRepository.ReportVersionRow;
import com.factory.central.report.service.ReportAssemblyService.AssemblyResult;
import com.factory.central.report.service.ReportIntervalResolver.ResolvedInterval;
import com.factory.central.report.service.ReportWindowNormalizer.NormalizedWindow;
import com.factory.central.report.web.dto.ReportWebDtos.AreaReportPreviewResponse;
import com.factory.central.report.web.dto.ReportWebDtos.AreaReportRequest;
import com.factory.central.report.web.dto.ReportWebDtos.AreaSummaryResponse;
import com.factory.central.report.web.dto.ReportWebDtos.FormatConfig;
import com.factory.central.report.web.dto.ReportWebDtos.ReportScope;
import com.factory.central.report.web.dto.ReportWebDtos.ReportWarning;
import java.io.OutputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class AreaReportService {

    private final AreaReportReadPort areaRead;
    private final ReportJdbcRepository repository;
    private final SiteBrandingService brandingService;
    private final ReportFormatJson formatJson;
    private final ReportWindowNormalizer windowNormalizer;
    private final ReportIntervalResolver intervalResolver;
    private final ReportAssemblyService assemblyService;
    private final RegistryScopeLookup scopeLookup;
    private final ReportProperties properties;
    private final ReportCsvExporter csvExporter;
    private final ReportXlsxExporter xlsxExporter;
    private final ReportPdfExporter pdfExporter;

    public AreaReportService(
            AreaReportReadPort areaRead,
            ReportJdbcRepository repository,
            SiteBrandingService brandingService,
            ReportFormatJson formatJson,
            ReportWindowNormalizer windowNormalizer,
            ReportIntervalResolver intervalResolver,
            ReportAssemblyService assemblyService,
            RegistryScopeLookup scopeLookup,
            ReportProperties properties,
            ReportCsvExporter csvExporter,
            ReportXlsxExporter xlsxExporter,
            ReportPdfExporter pdfExporter) {
        this.areaRead = areaRead;
        this.repository = repository;
        this.brandingService = brandingService;
        this.formatJson = formatJson;
        this.windowNormalizer = windowNormalizer;
        this.intervalResolver = intervalResolver;
        this.assemblyService = assemblyService;
        this.scopeLookup = scopeLookup;
        this.properties = properties;
        this.csvExporter = csvExporter;
        this.xlsxExporter = xlsxExporter;
        this.pdfExporter = pdfExporter;
    }

    public List<AreaSummaryResponse> listAreas(String siteId, String lineId) {
        return areaRead.listAreas(siteId, lineId).stream()
                .map(a -> new AreaSummaryResponse(a.id(), a.name(), a.linkedTagCount(), a.catalogParamCount()))
                .toList();
    }

    public AreaReportPreviewResponse preview(AreaReportRequest request) {
        ReportContext ctx = resolveBaseContext(request);
        int manualCount = 0;
        if (ctx.scopeIncludesManual()) {
            NormalizedWindow window = ctx.window();
            manualCount = areaRead.countManualRows(
                    request.siteId(),
                    request.lineId(),
                    request.areaId(),
                    window.from(),
                    window.to(),
                    properties.getManualRowCap() + 1);
            if (manualCount > properties.getManualRowCap()) {
                throw rowCap();
            }
        }
        return toPreview(ctx, manualCount);
    }

    public void download(AreaReportRequest request, OutputStream out) {
        if (request.format() == null) {
            throw new ReportException(ReportErrorCode.VALIDATION_FAILED, "format required", HttpStatus.BAD_REQUEST);
        }
        ReportContext base = resolveBaseContext(request);
        ResolvedInterval interval = intervalResolver.resolve(
                request.reportScope(), request.interval(), base.formatConfig().defaultInterval(), base.window());
        AssemblyResult assembled = assemblyService.assemble(request, base, interval, base.window());
        ReportExportData data = assembled.exportData();
        ZoneId zone = siteZone(request.siteId());
        byte[] logo = brandingService.logoBytes(request.siteId()).orElse(null);
        switch (request.format()) {
            case CSV -> csvExporter.write(out, data, zone);
            case XLSX -> xlsxExporter.write(out, data, zone, logo);
            case PDF -> pdfExporter.write(out, data, zone, logo);
        }
    }

    public String downloadFilename(AreaReportRequest request) {
        ReportContext ctx = resolveBaseContext(request);
        String slug = ctx.areaName().replaceAll("[^A-Za-z0-9_-]+", "-");
        if (slug.length() > 48) {
            slug = slug.substring(0, 48);
        }
        if (slug.isBlank()) {
            slug = "area";
        }
        String ext =
                switch (request.format()) {
                    case PDF -> "pdf";
                    case XLSX -> "xlsx";
                    case CSV -> "csv";
                };
        return "area-report-" + slug + "-" + request.reportScope().name() + "-rev" + ctx.revNo() + "." + ext;
    }

    private AreaReportPreviewResponse toPreview(ReportContext ctx, int manualCount) {
        return new AreaReportPreviewResponse(
                ctx.docNo(),
                ctx.revNo(),
                ctx.effectiveDate(),
                ctx.versionId(),
                ctx.versionStatus(),
                ctx.plantName(),
                ctx.caption(),
                ctx.logoPresent(),
                ctx.areaName(),
                ctx.request().reportScope(),
                ctx.window().from(),
                ctx.window().to(),
                ctx.resolvedInterval(),
                ctx.aggregationMode(),
                ctx.combinedLayout(),
                ctx.bucketCount(),
                manualCount,
                ctx.registeredColumns(),
                ctx.warnings());
    }

    private ReportContext resolveBaseContext(AreaReportRequest request) {
        AreaRef area = areaRead
                .findArea(request.siteId(), request.lineId(), request.areaId())
                .orElseThrow(() -> new ReportException(
                        ReportErrorCode.AREA_NOT_FOUND, "Area not found", HttpStatus.NOT_FOUND));
        NormalizedWindow window = windowNormalizer.normalize(request.from(), request.to());
        ReportVersionRow version = resolveVersion(request, area);
        FormatConfig formatConfig = formatJson.read(version.formatConfigJson());
        var branding = brandingService.get(request.siteId());
        List<ReportWarning> warnings = new ArrayList<>();
        if (request.reportScope() != ReportScope.MANUAL_ONLY
                && window.from().isBefore(Instant.now().minus(Duration.ofDays(90)))) {
            warnings.add(new ReportWarning(
                    "TELEMETRY_BEYOND_RETENTION", "Registered tag data may be incomplete beyond 90-day retention"));
        }
        ResolvedInterval interval = intervalResolver.resolve(
                request.reportScope(), request.interval(), formatConfig.defaultInterval(), window);
        return new ReportContext(
                area,
                window,
                version,
                formatConfig,
                branding.plantName(),
                branding.logoPresent(),
                interval.token(),
                interval.bucketCount(),
                (int) formatConfig.columns().stream()
                        .filter(c -> c.source() == com.factory.central.report.web.dto.ReportWebDtos.ColumnSource.REGISTERED)
                        .count(),
                warnings,
                request);
    }

    private ReportVersionRow resolveVersion(AreaReportRequest request, AreaRef area) {
        if (request.formatVersionId() != null) {
            ReportVersionRow row = repository
                    .findVersionById(request.formatVersionId())
                    .orElseThrow(() -> new ReportException(
                            ReportErrorCode.VERSION_NOT_FOUND, "Version not found", HttpStatus.NOT_FOUND));
            validateVersionScope(row, request, area);
            if (!"PUBLISHED".equals(row.status()) && !"ARCHIVED".equals(row.status())) {
                throw new ReportException(ReportErrorCode.FORMAT_NOT_PUBLISHED, "Not published", HttpStatus.CONFLICT);
            }
            return row;
        }
        return repository
                .findPublishedForScope(
                        request.siteId(), request.lineId(), request.areaId(), request.reportScope().name())
                .orElseThrow(() -> new ReportException(
                        ReportErrorCode.FORMAT_NOT_PUBLISHED, "No published format", HttpStatus.CONFLICT));
    }

    private void validateVersionScope(ReportVersionRow row, AreaReportRequest request, AreaRef area) {
        Optional<ReportJdbcRepository.ReportFormatRow> format = repository.findFormat(row.formatId());
        if (format.isEmpty()
                || !format.get().siteId().equals(request.siteId())
                || !format.get().lineId().equals(request.lineId())
                || !format.get().areaId().equals(area.id())
                || !format.get().reportScope().equals(request.reportScope().name())) {
            throw new ReportException(ReportErrorCode.SCOPE_MISMATCH, "Format scope mismatch", HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    private ZoneId siteZone(String siteId) {
        return scopeLookup
                .findSite(siteId)
                .map(s -> {
                    try {
                        return ZoneId.of(s.timezone());
                    } catch (Exception ignored) {
                        return ZoneId.of("UTC");
                    }
                })
                .orElse(ZoneId.of("UTC"));
    }

    static ReportException rowCap() {
        return new ReportException(
                ReportErrorCode.ROW_CAP_EXCEEDED, "Too many manual rows", HttpStatus.UNPROCESSABLE_ENTITY);
    }
}