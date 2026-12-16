package com.factory.central.logbook.web;

import com.factory.central.logbook.service.LogbookAreaAdminService;
import com.factory.central.logbook.web.dto.LogbookAreaDtos.LogbookAreaCreateRequest;
import com.factory.central.logbook.web.dto.LogbookAreaDtos.LogbookAreaRenameRequest;
import com.factory.central.logbook.web.dto.LogbookAreaDtos.LogbookAreaResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/admin/areas")
public class LogbookAreaAdminController {

    private final LogbookAreaAdminService service;

    public LogbookAreaAdminController(LogbookAreaAdminService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LogbookAreaResponse create(@Valid @RequestBody LogbookAreaCreateRequest request) {
        return service.create(request);
    }

    @PatchMapping("/{areaId}")
    public LogbookAreaResponse rename(
            @PathVariable UUID areaId,
            @RequestParam String siteId,
            @RequestParam String lineId,
            @Valid @RequestBody LogbookAreaRenameRequest request) {
        return service.rename(areaId, request, siteId, lineId);
    }
}