package com.factory.central.batchai.web;

import com.factory.central.batchai.service.BatchPhaseSummaryExtractor;
import com.factory.central.batchai.service.BatchPhaseSummaryQueryService;
import com.factory.central.batchai.web.dto.BatchPhaseSummaryDtos.BatchPhaseSummaryResponse;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/batch-ai/batches/{batchId}/phase-summaries")
public class BatchPhaseSummaryController {

    private final BatchPhaseSummaryQueryService queryService;
    private final BatchPhaseSummaryExtractor extractor;

    public BatchPhaseSummaryController(
            BatchPhaseSummaryQueryService queryService, BatchPhaseSummaryExtractor extractor) {
        this.queryService = queryService;
        this.extractor = extractor;
    }

    @GetMapping
    public List<BatchPhaseSummaryResponse> list(
            @PathVariable UUID batchId, @RequestParam(required = false) UUID phaseId) {
        return queryService.list(batchId, phaseId);
    }

    @PostMapping("/extract")
    public List<BatchPhaseSummaryResponse> extract(
            @PathVariable UUID batchId, @RequestParam(required = false) UUID phaseId) {
        return extractor.extractManual(batchId, phaseId);
    }
}