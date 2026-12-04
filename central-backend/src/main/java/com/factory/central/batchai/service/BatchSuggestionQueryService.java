package com.factory.central.batchai.service;

import com.factory.central.batchai.BatchAiMetrics;
import com.factory.central.batchai.BatchAiProperties;
import com.factory.central.batchai.domain.BatchAiErrorCode;
import com.factory.central.batchai.domain.BatchAiException;
import com.factory.central.batchai.domain.SuggestionDismissalReason;
import com.factory.central.batchai.domain.SuggestionStatus;
import com.factory.central.batchai.persistence.AiBatchSuggestionJdbcRepository;
import com.factory.central.batchai.persistence.AiBatchSuggestionRow;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.AiBatchSuggestionPageResponse;
import com.factory.central.batchai.web.dto.BatchSuggestionDtos.AiBatchSuggestionResponse;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BatchSuggestionQueryService {

    private final AiBatchSuggestionJdbcRepository repository;
    private final BatchSuggestionResponseMapper responseMapper;
    private final BatchAiProperties properties;
    private final BatchSuggestionStreamPublisher streamPublisher;
    private final BatchAiMetrics batchAiMetrics;

    public BatchSuggestionQueryService(
            AiBatchSuggestionJdbcRepository repository,
            BatchSuggestionResponseMapper responseMapper,
            BatchAiProperties properties,
            BatchSuggestionStreamPublisher streamPublisher,
            BatchAiMetrics batchAiMetrics) {
        this.repository = repository;
        this.responseMapper = responseMapper;
        this.properties = properties;
        this.streamPublisher = streamPublisher;
        this.batchAiMetrics = batchAiMetrics;
    }

    @Transactional(readOnly = true)
    public AiBatchSuggestionPageResponse list(UUID batchId, String status, int page, int size) {
        String statusFilter = parseStatus(status);
        int pageIndex = Math.max(0, page);
        int pageSize = Math.min(properties.getSuggestions().getMaxPageSize(), Math.max(1, size));
        if (size <= 0) {
            pageSize = properties.getSuggestions().getDefaultPageSize();
        }
        long total = repository.countByBatch(batchId, statusFilter);
        int totalPages = pageSize == 0 ? 0 : (int) Math.ceil(total / (double) pageSize);
        List<AiBatchSuggestionResponse> items = repository
                .listByBatch(batchId, statusFilter, pageSize, (long) pageIndex * pageSize)
                .stream()
                .map(responseMapper::toResponse)
                .toList();
        return new AiBatchSuggestionPageResponse(items, pageIndex, pageSize, total, totalPages);
    }

    @Transactional(readOnly = true)
    public AiBatchSuggestionResponse get(UUID suggestionId) {
        return repository
                .findById(suggestionId)
                .map(responseMapper::toResponse)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.AI_SUGGESTION_NOT_FOUND, "Suggestion not found", HttpStatus.NOT_FOUND));
    }

    @Transactional
    public AiBatchSuggestionResponse dismiss(
            UUID suggestionId, SuggestionDismissalReason reason, String reviewNote, String actorId, Instant now) {
        int updated = repository.dismissPending(suggestionId, reason, reviewNote, actorId, now);
        if (updated == 1) {
            AiBatchSuggestionRow row = repository.findById(suggestionId).orElseThrow();
            batchAiMetrics.recordDisposition(
                    row.siteId(),
                    row.lineId(),
                    "REJECTED",
                    BatchAiMetrics.dismissalReasonTag(reason));
            streamPublisher.publishUpdated(row, now);
            return responseMapper.toResponse(row);
        }
        AiBatchSuggestionRow current = repository
                .findById(suggestionId)
                .orElseThrow(() -> new BatchAiException(
                        BatchAiErrorCode.AI_SUGGESTION_NOT_FOUND, "Suggestion not found", HttpStatus.NOT_FOUND));
        if (!current.expiresAt().isAfter(now)) {
            throw new BatchAiException(
                    BatchAiErrorCode.AI_SUGGESTION_EXPIRED, "Suggestion expired", HttpStatus.CONFLICT);
        }
        throw new BatchAiException(
                BatchAiErrorCode.AI_SUGGESTION_NOT_PENDING, "Suggestion is not pending", HttpStatus.CONFLICT);
    }

    private static String parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String normalized = status.trim().toUpperCase(Locale.ROOT);
        boolean valid = Arrays.stream(SuggestionStatus.values()).anyMatch(s -> s.name().equals(normalized));
        if (!valid) {
            throw new BatchAiException(
                    BatchAiErrorCode.INVALID_PARAMETER, "Unknown suggestion status filter", HttpStatus.BAD_REQUEST);
        }
        return normalized;
    }
}