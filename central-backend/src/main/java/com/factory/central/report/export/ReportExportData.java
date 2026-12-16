package com.factory.central.report.export;

import com.factory.central.ingestion.read.QualityBucketRow;
import com.factory.central.logbook.read.AreaReportReadPort.ManualReadingRow;
import com.factory.central.report.service.ReportContext;
import com.factory.central.report.web.dto.ReportWebDtos.FormatColumn;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public record ReportExportData(
        ReportContext context,
        List<ManualReadingRow> manualRows,
        List<FormatColumn> registeredColumns,
        List<Instant> bucketStarts,
        Map<String, Map<Instant, QualityBucketRow>> bucketsByTag) {}