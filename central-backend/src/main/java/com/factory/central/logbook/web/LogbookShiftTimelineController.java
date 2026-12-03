package com.factory.central.logbook.web;

import com.factory.central.logbook.service.LogbookShiftTimelineService;
import com.factory.central.logbook.service.LogbookWindowValidator;
import com.factory.central.logbook.web.dto.LogbookTimelineDtos.ShiftTimelinePageResponse;
import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook")
public class LogbookShiftTimelineController {

    private final LogbookWindowValidator windowValidator;
    private final LogbookShiftTimelineService timelineService;

    public LogbookShiftTimelineController(
            LogbookWindowValidator windowValidator, LogbookShiftTimelineService timelineService) {
        this.windowValidator = windowValidator;
        this.timelineService = timelineService;
    }

    @GetMapping("/shift-timeline")
    public ShiftTimelinePageResponse shiftTimeline(
            @RequestParam String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        var scope = windowValidator.validateForShiftTimeline(siteId, lineId, from, to);
        int resolvedSize = windowValidator.normalizeShiftPageSize(size);
        windowValidator.validateShiftPagination(page, resolvedSize);
        return timelineService.page(scope, page, resolvedSize);
    }
}