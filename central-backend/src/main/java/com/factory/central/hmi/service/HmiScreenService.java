package com.factory.central.hmi.service;

import com.factory.central.hmi.HmiIdGenerator;
import com.factory.central.hmi.HmiProperties;
import com.factory.central.hmi.ast.HmiAstValidator;
import com.factory.central.hmi.ast.HmiCanonicalHash;
import com.factory.central.hmi.ast.HmiElement;
import com.factory.central.hmi.ast.HmiJsonCodec;
import com.factory.central.hmi.ast.HmiReferencedTagExtractor;
import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiException;
import com.factory.central.hmi.domain.HmiVersionStatus;
import com.factory.central.hmi.persistence.HmiJdbcRepository;
import com.factory.central.hmi.persistence.HmiScreenRow;
import com.factory.central.hmi.persistence.HmiVersionRow;
import com.factory.central.hmi.storage.HmiObjectStorage;
import com.factory.central.hmi.web.dto.HmiDtos;
import com.factory.central.registry.LineId;
import com.factory.central.registry.LineRepository;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class HmiScreenService {

    private final HmiJdbcRepository repository;
    private final LineRepository lineRepository;
    private final HmiIdGenerator idGenerator;
    private final HmiProperties properties;
    private final HmiJsonCodec jsonCodec;
    private final HmiAstValidator astValidator;
    private final HmiPublishValidator publishValidator;
    private final HmiCanonicalHash canonicalHash;
    private final HmiMarshaller marshaller;
    private final TagMappingRepository tagMappingRepository;
    private final HmiObjectStorage objectStorage;
    private final Clock clock;

    public HmiScreenService(
            HmiJdbcRepository repository,
            LineRepository lineRepository,
            HmiIdGenerator idGenerator,
            HmiProperties properties,
            HmiJsonCodec jsonCodec,
            HmiAstValidator astValidator,
            HmiPublishValidator publishValidator,
            HmiCanonicalHash canonicalHash,
            HmiMarshaller marshaller,
            TagMappingRepository tagMappingRepository,
            HmiObjectStorage objectStorage,
            Clock clock) {
        this.repository = repository;
        this.lineRepository = lineRepository;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.jsonCodec = jsonCodec;
        this.astValidator = astValidator;
        this.publishValidator = publishValidator;
        this.canonicalHash = canonicalHash;
        this.marshaller = marshaller;
        this.tagMappingRepository = tagMappingRepository;
        this.objectStorage = objectStorage;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<HmiDtos.HmiScreenResponse> listScreens(String siteId, String lineId) {
        requireLine(siteId, lineId);
        return repository.listScreens(siteId.trim(), lineId.trim()).stream()
                .map(marshaller::toScreenResponse)
                .toList();
    }

    @Transactional
    public HmiDtos.HmiScreenResponse createScreen(HmiDtos.HmiScreenCreateRequest request, String actorId) {
        String siteId = request.siteId().trim();
        String lineId = request.lineId().trim();
        requireLine(siteId, lineId);
        Instant now = clock.instant();
        UUID id = idGenerator.newId();
        repository.acquireLineAdvisoryLock(siteId, lineId);
        if (repository.countScreensForLine(siteId, lineId) >= properties.getMaxScreensPerLine()) {
            throw new HmiException(HmiErrorCode.SCREEN_CAP, "Screen cap exceeded", HttpStatus.CONFLICT);
        }
        if (request.isDefault()) {
            repository.clearDefaultForLine(siteId, lineId);
        }
        HmiScreenRow row = new HmiScreenRow(
                id,
                siteId,
                lineId,
                request.screenCode().trim(),
                request.name().trim(),
                request.isDefault(),
                actorId,
                now,
                now);
        try {
            repository.insertScreen(row);
        } catch (DataIntegrityViolationException ex) {
            throw new HmiException(HmiErrorCode.SCREEN_CODE_CONFLICT, "Screen code already exists", HttpStatus.CONFLICT);
        }
        return marshaller.toScreenResponse(row);
    }

    @Transactional(readOnly = true)
    public HmiDtos.HmiScreenResponse getScreen(UUID screenId) {
        return marshaller.toScreenResponse(requireScreen(screenId));
    }

    @Transactional
    public HmiDtos.HmiScreenResponse patchScreen(UUID screenId, HmiDtos.HmiScreenPatchRequest request) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        repository.lockScreenForUpdate(screenId).orElseThrow(() -> notFoundScreen());
        Instant now = clock.instant();
        if (Boolean.TRUE.equals(request.isDefault())) {
            repository.clearDefaultForLineExcept(screen.siteId(), screen.lineId(), screenId);
        }
        repository.updateScreenMeta(screenId, request.name(), request.isDefault(), now);
        return marshaller.toScreenResponse(requireScreen(screenId));
    }

    @Transactional
    public void deleteScreen(UUID screenId) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        repository.lockScreenForUpdate(screenId).orElseThrow(() -> notFoundScreen());
        List<String> keys = repository.collectBackgroundKeysForScreen(screenId);
        repository.enableScopeDelete();
        repository.deleteVersionsForScreen(screenId);
        repository.deleteScreen(screenId);
        if (keys.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (String key : keys) {
                    objectStorage.deleteQuietly(key);
                }
            }
        });
    }

    @Transactional(readOnly = true)
    public List<HmiDtos.HmiVersionResponse> listVersions(UUID screenId) {
        requireScreen(screenId);
        return repository.listVersions(screenId).stream()
                .map(marshaller::toVersionResponse)
                .toList();
    }

    @Transactional
    public HmiDtos.HmiVersionResponse createDraft(
            UUID screenId, HmiDtos.HmiDraftCreateRequest request, String actorId) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        repository.lockScreenForUpdate(screenId).orElseThrow(() -> notFoundScreen());
        if (repository.findDraft(screenId).isPresent()) {
            throw new HmiException(HmiErrorCode.DRAFT_EXISTS, "Draft already exists", HttpStatus.CONFLICT);
        }
        if (request == null) {
            HmiVersionRow published = repository
                    .findPublished(screenId)
                    .orElseThrow(() -> new HmiException(
                            HmiErrorCode.NO_PUBLISHED_VERSION, "No published version to clone", HttpStatus.BAD_REQUEST));
            return marshaller.toVersionResponse(insertDraftCopiedFrom(screen, published, actorId));
        }
        int canvasWidth = request.canvasWidth();
        int canvasHeight = request.canvasHeight();
        List<HmiElement> elements = jsonCodec.parseElements(request.elements());
        astValidator.validateDraft(canvasWidth, canvasHeight, elements);
        List<String> tagCodes = HmiReferencedTagExtractor.extract(elements);
        HmiVersionRow row = insertDraftFromScratch(screen, screenId, actorId, canvasWidth, canvasHeight, elements, tagCodes);
        return marshaller.toVersionResponse(row);
    }

    @Transactional
    public HmiDtos.HmiVersionResponse forkDraftFromVersion(UUID screenId, UUID sourceVersionId, String actorId) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        repository.lockScreenForUpdate(screenId).orElseThrow(() -> notFoundScreen());
        if (repository.findDraft(screenId).isPresent()) {
            throw new HmiException(HmiErrorCode.DRAFT_EXISTS, "Draft already exists", HttpStatus.CONFLICT);
        }
        HmiVersionRow source = repository
                .lockVersionForUpdate(screenId, sourceVersionId)
                .orElseThrow(() -> notFoundVersion());
        if (source.status() == HmiVersionStatus.DRAFT) {
            throw new HmiException(HmiErrorCode.VERSION_IMMUTABLE, "Version is immutable", HttpStatus.CONFLICT);
        }
        return marshaller.toVersionResponse(insertDraftCopiedFrom(screen, source, actorId));
    }

    @Transactional(readOnly = true)
    public HmiDtos.HmiVersionResponse getVersion(UUID screenId, UUID versionId) {
        return marshaller.toVersionResponse(requireVersion(screenId, versionId));
    }

    @Transactional
    public HmiDtos.HmiVersionResponse updateDraft(
            UUID screenId, UUID versionId, HmiDtos.HmiDraftUpdateRequest request) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        HmiVersionRow current = repository
                .lockVersionForUpdate(screenId, versionId)
                .orElseThrow(() -> notFoundVersion());
        if (current.status() != HmiVersionStatus.DRAFT) {
            throw new HmiException(HmiErrorCode.VERSION_IMMUTABLE, "Version is immutable", HttpStatus.CONFLICT);
        }
        if (current.revision() != request.expectedRevision()) {
            throw new HmiException(HmiErrorCode.VERSION_CONFLICT, "Revision conflict", HttpStatus.CONFLICT);
        }
        List<HmiElement> elements = jsonCodec.parseElements(request.elements());
        astValidator.validateDraft(request.canvasWidth(), request.canvasHeight(), elements);
        List<String> tagCodes = HmiReferencedTagExtractor.extract(elements);
        HmiVersionRow updated = new HmiVersionRow(
                current.id(),
                current.screenId(),
                current.versionNumber(),
                current.status(),
                current.revision() + 1,
                request.canvasWidth(),
                request.canvasHeight(),
                current.backgroundObjectKey(),
                current.backgroundContentType(),
                jsonCodec.writeElements(elements),
                tagCodes,
                null,
                current.ownerActorId(),
                current.createdBy(),
                current.createdAt(),
                null,
                null);
        repository.updateDraftVersion(updated);
        return marshaller.toVersionResponse(requireVersion(screenId, versionId));
    }

    @Transactional
    public void deleteVersion(UUID screenId, UUID versionId) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        HmiVersionRow row = repository
                .lockVersionForUpdate(screenId, versionId)
                .orElseThrow(() -> notFoundVersion());
        if (row.status() == HmiVersionStatus.PUBLISHED) {
            throw new HmiException(HmiErrorCode.VERSION_IMMUTABLE, "Version is immutable", HttpStatus.CONFLICT);
        }
        removeVersionAndOrphanBackground(screenId, row);
    }

    @Transactional
    public HmiDtos.HmiVersionResponse publish(UUID screenId, UUID versionId, HmiDtos.HmiPublishRequest request, String actorId) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        repository.lockScreenForUpdate(screenId).orElseThrow(() -> notFoundScreen());
        HmiVersionRow draft = lockDraft(screenId, versionId, request.expectedRevision());
        return promoteDraftToPublished(screen, draft, actorId);
    }

    @Transactional
    public HmiDtos.HmiVersionResponse republishArchived(UUID screenId, UUID sourceVersionId, String actorId) {
        HmiScreenRow screen = requireScreen(screenId);
        repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
        repository.lockScreenForUpdate(screenId).orElseThrow(() -> notFoundScreen());
        if (repository.findDraft(screenId).isPresent()) {
            throw new HmiException(HmiErrorCode.DRAFT_EXISTS, "Draft already exists", HttpStatus.CONFLICT);
        }
        HmiVersionRow source = repository
                .lockVersionForUpdate(screenId, sourceVersionId)
                .orElseThrow(() -> notFoundVersion());
        if (source.status() != HmiVersionStatus.ARCHIVED) {
            throw new HmiException(
                    HmiErrorCode.VERSION_IMMUTABLE, "Only archived versions can be republished", HttpStatus.CONFLICT);
        }
        HmiVersionRow draft = insertDraftCopiedFrom(screen, source, actorId);
        HmiDtos.HmiVersionResponse published = promoteDraftToPublished(screen, draft, actorId);
        removeVersionAndOrphanBackground(screen.id(), source);
        return published;
    }

    private HmiDtos.HmiVersionResponse promoteDraftToPublished(HmiScreenRow screen, HmiVersionRow draft, String actorId) {
        var publishedOpt = repository.lockPublishedForUpdate(screen.id());
        List<HmiElement> elements = jsonCodec.readElements(draft.elementsJson());
        astValidator.validateDraft(draft.canvasWidth(), draft.canvasHeight(), elements);
        publishValidator.validateForPublish(screen, elements, draft.referencedTagCodes());
        publishedOpt.ifPresent(p -> repository.archivePublished(p.id()));
        String hash = canonicalHash.compute(screen, draft, elements);
        Instant now = clock.instant();
        repository.promoteToPublished(screen.id(), draft.id(), hash, actorId, now);
        return marshaller.toVersionResponse(requireVersion(screen.id(), draft.id()));
    }

    private void removeVersionAndOrphanBackground(UUID screenId, HmiVersionRow row) {
        String bgKey = row.backgroundObjectKey();
        repository.deleteVersion(screenId, row.id());
        if (bgKey != null && repository.countVersionsWithBackgroundKey(screenId, bgKey) == 0) {
            scheduleBackgroundDeleteAfterCommit(bgKey);
        }
    }

    @Transactional(readOnly = true)
    public HmiScreenRow requireScreenForBackground(UUID screenId) {
        return requireScreen(screenId);
    }

    @Transactional(readOnly = true)
    public HmiDtos.HmiRuntimeResponse runtime(String siteId, String lineId, String screenCodeOrNull) {
        requireLine(siteId, lineId);
        HmiScreenRow screen;
        if (screenCodeOrNull == null || screenCodeOrNull.isBlank()) {
            screen = repository
                    .findDefaultScreen(siteId.trim(), lineId.trim())
                    .orElseThrow(() -> new HmiException(
                            HmiErrorCode.SCREEN_NOT_FOUND, "No default screen", HttpStatus.NOT_FOUND));
        } else {
            screen = repository
                    .findScreenByCode(siteId.trim(), lineId.trim(), screenCodeOrNull.trim())
                    .orElseThrow(() -> notFoundScreen());
        }
        HmiVersionRow version = repository
                .findPublished(screen.id())
                .orElseThrow(() -> new HmiException(
                        HmiErrorCode.NO_PUBLISHED_VERSION, "No published version", HttpStatus.NOT_FOUND));
        List<HmiDtos.HmiTagMeta> tags = resolveTagMeta(screen, version.referencedTagCodes());
        var runtimeScreen =
                new HmiDtos.HmiRuntimeScreen(screen.id(), screen.screenCode(), screen.name(), screen.isDefault(), screen.siteId(), screen.lineId());
        return new HmiDtos.HmiRuntimeResponse(runtimeScreen, marshaller.toVersionResponse(version), tags);
    }

    private List<HmiDtos.HmiTagMeta> resolveTagMeta(HmiScreenRow screen, List<String> codes) {
        List<HmiDtos.HmiTagMeta> out = new ArrayList<>();
        for (String code : codes) {
            tagMappingRepository
                    .findBySiteIdAndLineIdAndTagCode(screen.siteId(), screen.lineId(), code)
                    .ifPresent(tag -> out.add(toMeta(tag)));
        }
        return out;
    }

    private static HmiDtos.HmiTagMeta toMeta(TagMapping tag) {
        return new HmiDtos.HmiTagMeta(
                tag.getTagCode(),
                tag.getDescription(),
                tag.getUnit(),
                tag.getDataType().name(),
                tag.isWritable(),
                tag.getMinValue(),
                tag.getMaxValue(),
                tag.getLifecycle().name());
    }

    private HmiVersionRow insertDraftCopiedFrom(HmiScreenRow screen, HmiVersionRow source, String actorId) {
        List<HmiElement> elements = jsonCodec.readElements(source.elementsJson());
        return insertDraftFromScratch(
                screen,
                screen.id(),
                actorId,
                source.canvasWidth(),
                source.canvasHeight(),
                elements,
                source.referencedTagCodes(),
                source.backgroundObjectKey(),
                source.backgroundContentType(),
                jsonCodec.writeElements(elements));
    }

    private HmiVersionRow insertDraftFromScratch(
            HmiScreenRow screen,
            UUID screenId,
            String actorId,
            int canvasWidth,
            int canvasHeight,
            List<HmiElement> elements,
            List<String> tagCodes) {
        return insertDraftFromScratch(
                screen,
                screenId,
                actorId,
                canvasWidth,
                canvasHeight,
                elements,
                tagCodes,
                null,
                null,
                jsonCodec.writeElements(elements));
    }

    private HmiVersionRow insertDraftFromScratch(
            HmiScreenRow screen,
            UUID screenId,
            String actorId,
            int canvasWidth,
            int canvasHeight,
            List<HmiElement> elements,
            List<String> tagCodes,
            String bgKey,
            String bgType,
            String elementsJson) {
        int versionNumber = repository.maxVersionNumber(screenId) + 1;
        Instant now = clock.instant();
        HmiVersionRow row = new HmiVersionRow(
                idGenerator.newId(),
                screenId,
                versionNumber,
                HmiVersionStatus.DRAFT,
                1,
                canvasWidth,
                canvasHeight,
                bgKey,
                bgType,
                elementsJson,
                tagCodes,
                null,
                screen.ownerActorId(),
                actorId,
                now,
                null,
                null);
        repository.insertVersion(row);
        return row;
    }

    private void scheduleBackgroundDeleteAfterCommit(String objectKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                objectStorage.deleteQuietly(objectKey);
            }
        });
    }

    private HmiVersionRow lockDraft(UUID screenId, UUID versionId, int expectedRevision) {
        HmiVersionRow row = repository
                .lockVersionForUpdate(screenId, versionId)
                .orElseThrow(() -> notFoundVersion());
        if (row.status() != HmiVersionStatus.DRAFT) {
            throw new HmiException(HmiErrorCode.VERSION_NOT_DRAFT, "Version is not draft", HttpStatus.CONFLICT);
        }
        if (row.revision() != expectedRevision) {
            throw new HmiException(HmiErrorCode.VERSION_CONFLICT, "Revision conflict", HttpStatus.CONFLICT);
        }
        return row;
    }

    private HmiScreenRow requireScreen(UUID screenId) {
        return repository.findScreen(screenId).orElseThrow(() -> notFoundScreen());
    }

    private HmiVersionRow requireVersion(UUID screenId, UUID versionId) {
        return repository.findVersion(screenId, versionId).orElseThrow(() -> notFoundVersion());
    }

    private void requireLine(String siteId, String lineId) {
        if (!lineRepository.existsById(new LineId(siteId.trim(), lineId.trim()))) {
            throw new HmiException(HmiErrorCode.LINE_NOT_FOUND, "Line not found", HttpStatus.NOT_FOUND);
        }
    }

    private static HmiException notFoundScreen() {
        return new HmiException(HmiErrorCode.SCREEN_NOT_FOUND, "Screen not found", HttpStatus.NOT_FOUND);
    }

    private static HmiException notFoundVersion() {
        return new HmiException(HmiErrorCode.VERSION_NOT_FOUND, "Version not found", HttpStatus.NOT_FOUND);
    }
}