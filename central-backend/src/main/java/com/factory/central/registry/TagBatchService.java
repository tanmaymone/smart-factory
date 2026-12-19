package com.factory.central.registry;

import com.factory.central.access.ActorContext;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batch import defaults new rows to DRAFT (no live cache write). Explicit
 * {@code lifecycle} on a row can still demote a previously live tag; reconciliation
 * uses {@link RegistryLiveness} so site/line parents participate in the gate.
 */
@Service
public class TagBatchService {

    private static final int LOCK_ATTEMPTS = 3;

    private final TagMappingRepository tagMappingRepository;
    private final LineRepository lineRepository;
    private final SiteRepository siteRepository;
    private final RegistryLivenessService livenessService;
    private final SiteConfigRevisionService revisionService;
    private final JdbcTemplate jdbcTemplate;

    public TagBatchService(
            TagMappingRepository tagMappingRepository,
            LineRepository lineRepository,
            SiteRepository siteRepository,
            RegistryLivenessService livenessService,
            SiteConfigRevisionService revisionService,
            JdbcTemplate jdbcTemplate) {
        this.tagMappingRepository = tagMappingRepository;
        this.lineRepository = lineRepository;
        this.siteRepository = siteRepository;
        this.livenessService = livenessService;
        this.revisionService = revisionService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public TagBatchResponse importBatch(ActorContext actor, List<TagBatchRowInput> rows) {
        List<TagBatchRowResult> results = new ArrayList<>();
        int created = 0;
        int updated = 0;
        int failed = 0;
        Map<String, Boolean> priorLive = new HashMap<>();
        Set<String> touchedKeys = new HashSet<>();
        Set<String> revisionBumpSites = new TreeSet<>();

        int index = 0;
        for (TagBatchRowInput input : rows) {
            index++;
            TagBatchValidator.ParsedRowHolder holder = new TagBatchValidator.ParsedRowHolder();
            List<TagBatchRowError> errors = new ArrayList<>(TagBatchValidator.validate(input, holder));
            String tagCodeHint = blankToNull(input.get("tagCode"));

            if (!errors.isEmpty() || holder.value == null) {
                failed++;
                results.add(TagBatchRowResult.of(
                        index, input.sourceLine(), tagCodeHint, TagBatchRowOutcome.FAILED, null, errors));
                continue;
            }

            TagBatchValidator.ParsedRow parsed = holder.value;
            if (lineRepository.findById(new LineId(parsed.siteId(), parsed.lineId())).isEmpty()) {
                failed++;
                results.add(TagBatchRowResult.of(
                        index,
                        input.sourceLine(),
                        parsed.tagCode(),
                        TagBatchRowOutcome.FAILED,
                        null,
                        List.of(new TagBatchRowError(
                                "lineId",
                                RegistryErrorCode.LINE_NOT_FOUND,
                                "Line not found: " + parsed.siteId() + "/" + parsed.lineId()))));
                continue;
            }

            String key = key(parsed.siteId(), parsed.lineId(), parsed.tagCode());
            if (!priorLive.containsKey(key)) {
                priorLive.put(key, isLiveNow(parsed.siteId(), parsed.lineId(), parsed.tagCode()));
            }

            try {
                RowWrite write = writeRow(parsed);
                if (write.created()) {
                    created++;
                } else {
                    updated++;
                }
                touchedKeys.add(key);
                if (write.bumpRevision()) {
                    revisionBumpSites.add(write.tag().getSiteId());
                }
                results.add(TagBatchRowResult.of(
                        index,
                        input.sourceLine(),
                        write.tag().getTagCode(),
                        write.created() ? TagBatchRowOutcome.CREATED : TagBatchRowOutcome.UPDATED,
                        write.tag().getId(),
                        List.of()));
            } catch (RowFailure ex) {
                failed++;
                results.add(TagBatchRowResult.of(
                        index,
                        input.sourceLine(),
                        parsed.tagCode(),
                        TagBatchRowOutcome.FAILED,
                        null,
                        List.of(ex.error())));
            } catch (DataAccessException ex) {
                if (isFatal(ex)) {
                    throw ex;
                }
                failed++;
                results.add(TagBatchRowResult.of(
                        index,
                        input.sourceLine(),
                        parsed.tagCode(),
                        TagBatchRowOutcome.FAILED,
                        null,
                        List.of(rowSqlError(ex))));
            }
        }

        revisionService.bumpAll(revisionBumpSites);

        for (String key : touchedKeys) {
            String[] parts = key.split("\\|", 3);
            boolean before = Boolean.TRUE.equals(priorLive.get(key));
            boolean after = isLiveNow(parts[0], parts[1], parts[2]);
            if (!after) {
                if (before) {
                    livenessService.removeCacheEntry(parts[0], parts[1], parts[2]);
                } else {
                    livenessService.reconcileCache(parts[0], parts[1], parts[2]);
                }
            }
        }

        return new TagBatchResponse(rows.size(), created, updated, failed, results);
    }

    @Transactional
    public TagBatchResponse importCsv(ActorContext actor, String body) {
        TagBatchCsvParser.ParseResult parsed = TagBatchCsvParser.parse(body);
        if (!parsed.ok()) {
            throw new RegistryException(
                    RegistryErrorCode.VALIDATION_FAILED,
                    parsed.message(),
                    HttpStatus.BAD_REQUEST,
                    parsed.errors());
        }
        return importBatch(actor, parsed.rows());
    }

    private RowWrite writeRow(TagBatchValidator.ParsedRow parsed) {
        return jdbcTemplate.execute((ConnectionCallback<RowWrite>) conn -> writeRowOnConnection(conn, parsed));
    }

    private RowWrite writeRowOnConnection(Connection conn, TagBatchValidator.ParsedRow parsed) {
        Savepoint savepoint;
        try {
            savepoint = conn.setSavepoint();
        } catch (SQLException ex) {
            throw new IllegalStateException("Unable to create registry batch savepoint", ex);
        }
        try {
            RowWrite write = lockOrInsert(parsed);
            releaseQuietly(conn, savepoint, null);
            return write;
        } catch (RuntimeException | Error ex) {
            rollbackQuietly(conn, savepoint, ex);
            throw ex;
        }
    }

    private RowWrite lockOrInsert(TagBatchValidator.ParsedRow parsed) {
        for (int attempt = 0; attempt < LOCK_ATTEMPTS; attempt++) {
            Optional<TagMapping> locked = tagMappingRepository.lockBySiteIdAndLineIdAndTagCode(
                    parsed.siteId(), parsed.lineId(), parsed.tagCode());
            if (locked.isPresent()) {
                return updateExisting(locked.get(), parsed);
            }
            Optional<TagMapping> inserted =
                    tagMappingRepository.insertOnConflictDoNothing(newDraft(parsed));
            if (inserted.isPresent()) {
                return new RowWrite(inserted.get(), true, true);
            }
        }
        throw new RowFailure(new TagBatchRowError(
                "tagCode", RegistryErrorCode.TAG_CODE_EXISTS, "Tag code already exists for site/line"));
    }

    private RowWrite updateExisting(TagMapping existing, TagBatchValidator.ParsedRow parsed) {
        // M3.5 GOOD-probe before ACTIVE address edits is enforced in the onboarding/registry UI
        // (sessionStorage + POST /api/onboarding/probe), not via LatestTagCache telemetry on batch import.
        RegistryLifecycle lifecycle = parsed.lifecycleExplicit() ? parsed.lifecycle() : null;
        TagMapping edgeBefore = existing.copyEdgeManifestSnapshot();
        existing.applyBatch(
                parsed.description(),
                parsed.protocol(),
                parsed.endpointUrl(),
                parsed.externalAddress(),
                parsed.dataType(),
                parsed.unit(),
                parsed.writable(),
                parsed.minValue(),
                parsed.maxValue(),
                parsed.deadband(),
                parsed.warningLow(),
                parsed.warningHigh(),
                parsed.criticalLow(),
                parsed.criticalHigh(),
                parsed.interlockRuleKey(),
                parsed.critical(),
                parsed.criticalExplicit(),
                lifecycle);
        if (tagMappingRepository.update(existing) != 1) {
            throw new RowFailure(
                    new TagBatchRowError("tagCode", RegistryErrorCode.TAG_NOT_FOUND, "Tag mapping not found"));
        }
        return new RowWrite(existing, false, !edgeBefore.edgeManifestFieldsEqual(existing));
    }

    private TagMapping newDraft(TagBatchValidator.ParsedRow parsed) {
        RegistryLifecycle lifecycle =
                parsed.lifecycleExplicit() ? parsed.lifecycle() : RegistryLifecycle.DRAFT;
        return TagMapping.create(
                UUID.randomUUID(),
                new TagMappingRequest(
                        parsed.siteId(),
                        parsed.lineId(),
                        parsed.tagCode(),
                        parsed.description(),
                        parsed.protocol(),
                        parsed.endpointUrl(),
                        parsed.externalAddress(),
                        parsed.dataType(),
                        parsed.unit(),
                        parsed.writable(),
                        parsed.minValue(),
                        parsed.maxValue(),
                        parsed.deadband(),
                        parsed.warningLow(),
                        parsed.warningHigh(),
                        parsed.criticalLow(),
                        parsed.criticalHigh(),
                        parsed.interlockRuleKey(),
                        parsed.criticalExplicit() ? parsed.critical() : Boolean.FALSE,
                        lifecycle));
    }

    private boolean isLiveNow(String siteId, String lineId, String tagCode) {
        Optional<TagMapping> tag =
                tagMappingRepository.findBySiteIdAndLineIdAndTagCode(siteId, lineId, tagCode);
        if (tag.isEmpty()) {
            return false;
        }
        Site site = siteRepository.findById(siteId).orElse(null);
        Line line = lineRepository.findById(new LineId(siteId, lineId)).orElse(null);
        return RegistryLiveness.isLive(site, line, tag.get());
    }

    private static TagBatchRowError rowSqlError(DataAccessException ex) {
        if (ex instanceof DataIntegrityViolationException) {
            return new TagBatchRowError(
                    "tagCode", RegistryErrorCode.TAG_CODE_EXISTS, "Tag code already exists for site/line");
        }
        return new TagBatchRowError(
                "tagCode", RegistryErrorCode.VALIDATION_FAILED, "Tag row could not be saved");
    }

    private static boolean isFatal(DataAccessException ex) {
        if (ex instanceof QueryTimeoutException || ex instanceof DataAccessResourceFailureException) {
            return true;
        }
        Throwable current = ex;
        for (int depth = 0; depth < 16 && current != null; depth++) {
            if (current instanceof SQLException sql && "57014".equals(sql.getSQLState())) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static void rollbackQuietly(Connection conn, Savepoint savepoint, Throwable primary) {
        try {
            conn.rollback(savepoint);
        } catch (SQLException rollbackEx) {
            primary.addSuppressed(rollbackEx);
        } finally {
            releaseQuietly(conn, savepoint, primary);
        }
    }

    private static void releaseQuietly(Connection conn, Savepoint savepoint, Throwable primary) {
        try {
            conn.releaseSavepoint(savepoint);
        } catch (SQLException releaseEx) {
            if (primary != null) {
                primary.addSuppressed(releaseEx);
            }
        }
    }

    private static String key(String siteId, String lineId, String tagCode) {
        return siteId + '|' + lineId + '|' + tagCode;
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private record RowWrite(TagMapping tag, boolean created, boolean bumpRevision) {}

    private static final class RowFailure extends RuntimeException {
        private final TagBatchRowError error;

        private RowFailure(TagBatchRowError error) {
            super(error.message());
            this.error = error;
        }

        private TagBatchRowError error() {
            return error;
        }
    }
}
