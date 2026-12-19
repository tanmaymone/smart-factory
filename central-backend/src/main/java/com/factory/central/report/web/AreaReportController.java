package com.factory.central.report.web;

import com.factory.central.exportgate.ExportConcurrencyGate;
import com.factory.central.exportgate.ExportPermit;
import com.factory.central.report.service.AreaReportService;
import com.factory.central.report.web.dto.ReportWebDtos.AreaReportPreviewResponse;
import com.factory.central.report.web.dto.ReportWebDtos.AreaReportRequest;
import com.factory.central.report.web.dto.ReportWebDtos.AreaSummaryResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/report")
public class AreaReportController {

    private final AreaReportService areaReportService;
    private final ExportConcurrencyGate exportGate;

    public AreaReportController(AreaReportService areaReportService, ExportConcurrencyGate exportGate) {
        this.areaReportService = areaReportService;
        this.exportGate = exportGate;
    }

    @GetMapping("/areas")
    public List<AreaSummaryResponse> areas(@RequestParam String siteId, @RequestParam String lineId) {
        return areaReportService.listAreas(siteId, lineId);
    }

    @PostMapping("/area-reports/preview")
    public AreaReportPreviewResponse preview(@Valid @RequestBody AreaReportRequest request) {
        try (ExportPermit ignored = exportGate.acquireOrThrow()) {
            return areaReportService.preview(request);
        }
    }

    @PostMapping("/area-reports/download")
    public void download(@Valid @RequestBody AreaReportRequest request, HttpServletResponse response) throws Exception {
        try (ExportPermit ignored = exportGate.acquireOrThrow()) {
            String filename = areaReportService.downloadFilename(request);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            MediaType type =
                    switch (request.format()) {
                        case PDF -> MediaType.APPLICATION_PDF;
                        case XLSX -> MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                        case CSV -> MediaType.parseMediaType("text/csv; charset=utf-8");
                    };
            response.setContentType(type.toString());
            areaReportService.download(request, response.getOutputStream());
            response.flushBuffer();
        }
    }
}