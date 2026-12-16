package com.factory.central.report.service;

import com.factory.central.logbook.read.AreaReportReadPort.AreaRef;
import com.factory.central.report.persistence.ReportJdbcRepository.ReportVersionRow;
import com.factory.central.report.service.ReportWindowNormalizer.NormalizedWindow;
import com.factory.central.report.web.dto.ReportWebDtos.AggregationMode;
import com.factory.central.report.web.dto.ReportWebDtos.AreaReportRequest;
import com.factory.central.report.web.dto.ReportWebDtos.CombinedLayout;
import com.factory.central.report.web.dto.ReportWebDtos.FormatConfig;
import com.factory.central.report.web.dto.ReportWebDtos.ReportScope;
import com.factory.central.report.web.dto.ReportWebDtos.ReportWarning;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ReportContext(
        AreaRef area,
        NormalizedWindow window,
        ReportVersionRow version,
        FormatConfig formatConfig,
        String plantName,
        boolean logoPresent,
        String resolvedInterval,
        int bucketCount,
        int registeredColumns,
        List<ReportWarning> warnings,
        AreaReportRequest request) {

    public String areaName() {
        return area.name();
    }

    public String docNo() {
        return version.docNo();
    }

    public int revNo() {
        return version.revNo() == null ? 0 : version.revNo();
    }

    public LocalDate effectiveDate() {
        return version.effectiveDate();
    }

    public UUID versionId() {
        return version.id();
    }

    public String versionStatus() {
        return version.status();
    }

    public String caption() {
        return version.captionTemplate()
                .replace("{areaName}", area.name())
                .replace("{reportScopeLabel}", scopeLabel(request.reportScope()));
    }

    public AggregationMode aggregationMode() {
        return request.aggregationMode() != null ? request.aggregationMode() : formatConfig.aggregationMode();
    }

    public CombinedLayout combinedLayout() {
        return formatConfig.combinedLayout();
    }

    public boolean scopeIncludesManual() {
        return request.reportScope() == ReportScope.MANUAL_ONLY || request.reportScope() == ReportScope.COMBINED;
    }

    private static String scopeLabel(ReportScope scope) {
        return switch (scope) {
            case MANUAL_ONLY -> "Manual Logbook";
            case REGISTERED_ONLY -> "Registered Tags";
            case COMBINED -> "Area Logbook";
        };
    }
}