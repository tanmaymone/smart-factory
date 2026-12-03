package com.factory.central.logbook.web;

import com.factory.central.logbook.service.LogbookActiveTagWizardService;
import com.factory.central.logbook.service.LogbookCatalogService;
import com.factory.central.logbook.web.dto.LogbookActiveTagDtos.CreateParametersFromActiveTagsRequest;
import com.factory.central.logbook.web.dto.LogbookActiveTagDtos.CreateParametersFromActiveTagsResponse;
import com.factory.central.logbook.web.dto.LogbookActiveTagDtos.EligibleActiveTagResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.CatalogImportResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.LogbookEquipmentResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.LogbookParameterResponse;
import com.factory.central.logbook.web.dto.LogbookDtos.UpdateLogbookParameterRequest;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/logbook/admin")
public class LogbookCatalogAdminController {

    private final LogbookCatalogService catalogService;
    private final LogbookActiveTagWizardService activeTagWizardService;

    public LogbookCatalogAdminController(
            LogbookCatalogService catalogService, LogbookActiveTagWizardService activeTagWizardService) {
        this.catalogService = catalogService;
        this.activeTagWizardService = activeTagWizardService;
    }

    @GetMapping("/equipment")
    public List<LogbookEquipmentResponse> listEquipment(
            @RequestParam String siteId,
            @RequestParam(required = false) String lineId,
            @RequestParam(required = false) String area,
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return catalogService.listEquipment(siteId, lineId, area, includeInactive);
    }

    @GetMapping("/catalog/template")
    public ResponseEntity<byte[]> template() throws IOException {
        return xlsxAttachment(catalogService.catalogTemplate(), "logbook-catalog-template.xlsx");
    }

    @GetMapping("/catalog/export")
    public ResponseEntity<byte[]> export(@RequestParam String siteId, @RequestParam String lineId)
            throws IOException {
        String filename = "logbook-catalog-" + siteId + "-" + lineId + ".xlsx";
        return xlsxAttachment(catalogService.exportCatalog(siteId, lineId), filename);
    }

    @PostMapping(value = "/catalog/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CatalogImportResponse importCatalog(
            @RequestParam String siteId,
            @RequestParam String lineId,
            @RequestPart("file") MultipartFile file) {
        return catalogService.importCatalog(siteId, lineId, file);
    }

    @GetMapping("/active-tags")
    public List<EligibleActiveTagResponse> listActiveTags(
            @RequestParam String siteId, @RequestParam String lineId) {
        return activeTagWizardService.listEligibleActiveTags(siteId, lineId);
    }

    @PostMapping("/parameters/from-active-tags")
    public CreateParametersFromActiveTagsResponse createFromActiveTags(
            @org.springframework.web.bind.annotation.RequestBody
                    @jakarta.validation.Valid CreateParametersFromActiveTagsRequest request) {
        return activeTagWizardService.createFromActiveTags(request);
    }

    @PutMapping("/parameters/{parameterId}")
    public LogbookParameterResponse updateParameter(
            @PathVariable UUID parameterId, @org.springframework.web.bind.annotation.RequestBody UpdateLogbookParameterRequest request) {
        return catalogService.updateParameter(parameterId, request);
    }

    @DeleteMapping("/equipment/{equipmentId}")
    public ResponseEntity<Void> deleteEquipment(@PathVariable UUID equipmentId) {
        catalogService.deleteEquipment(equipmentId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/parameters/{parameterId}")
    public ResponseEntity<Void> deleteParameter(@PathVariable UUID parameterId) {
        catalogService.deleteParameter(parameterId);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<byte[]> xlsxAttachment(byte[] body, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(body);
    }
}