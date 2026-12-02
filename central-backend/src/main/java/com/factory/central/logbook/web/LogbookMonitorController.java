package com.factory.central.logbook.web;

import com.factory.central.logbook.service.LogbookMonitorService;
import com.factory.central.logbook.service.LogbookWindowValidator;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookMonitorOverviewResponse;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/monitor")
public class LogbookMonitorController {

    private final LogbookWindowValidator windowValidator;
    private final LogbookMonitorService monitorService;

    public LogbookMonitorController(LogbookWindowValidator windowValidator, LogbookMonitorService monitorService) {
        this.windowValidator = windowValidator;
        this.monitorService = monitorService;
    }

    @GetMapping("/overview")
    public LogbookMonitorOverviewResponse overview(
            @RequestParam String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        var scope = windowValidator.validateForMonitor(siteId, lineId, from, to);
        return monitorService.overview(scope);
    }
}