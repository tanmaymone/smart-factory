package com.factory.central.logbook.web;

import com.factory.central.logbook.service.LogbookCatalogService;
import com.factory.central.logbook.web.dto.LogbookDtos.EquipmentByQrResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logbook/equipment")
public class LogbookEquipmentController {

    private final LogbookCatalogService catalogService;

    public LogbookEquipmentController(LogbookCatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/by-qr/{qrToken}")
    public EquipmentByQrResponse byQr(@PathVariable UUID qrToken) {
        return catalogService.findByQr(qrToken);
    }
}