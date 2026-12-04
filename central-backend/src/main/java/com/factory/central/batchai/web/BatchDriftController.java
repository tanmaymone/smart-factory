package com.factory.central.batchai.web;

import com.factory.central.batchai.service.BatchDriftSnapshotService;
import com.factory.central.batchai.web.dto.BatchDriftDtos.BatchDriftSnapshotResponse;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/batch-ai/batches/{batchId}")
public class BatchDriftController {

    private final BatchDriftSnapshotService driftSnapshotService;

    public BatchDriftController(BatchDriftSnapshotService driftSnapshotService) {
        this.driftSnapshotService = driftSnapshotService;
    }

    @GetMapping("/drift")
    public BatchDriftSnapshotResponse drift(@PathVariable UUID batchId) {
        return driftSnapshotService.snapshot(batchId);
    }
}