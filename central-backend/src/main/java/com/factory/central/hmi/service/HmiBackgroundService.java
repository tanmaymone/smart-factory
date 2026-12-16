package com.factory.central.hmi.service;

import com.factory.central.hmi.HmiIdGenerator;
import com.factory.central.hmi.HmiProperties;
import com.factory.central.hmi.domain.HmiErrorCode;
import com.factory.central.hmi.domain.HmiException;
import com.factory.central.hmi.domain.HmiVersionStatus;
import com.factory.central.hmi.persistence.HmiJdbcRepository;
import com.factory.central.hmi.persistence.HmiScreenRow;
import com.factory.central.hmi.persistence.HmiVersionRow;
import com.factory.central.hmi.storage.HmiImageSniffer;
import com.factory.central.hmi.storage.HmiObjectStorage;
import com.factory.central.hmi.storage.S3HmiObjectStorage;
import com.factory.central.hmi.web.dto.HmiDtos;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class HmiBackgroundService {

    private final HmiJdbcRepository repository;
    private final HmiObjectStorage objectStorage;
    private final HmiIdGenerator idGenerator;
    private final HmiProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final HmiScreenService screenService;

    public HmiBackgroundService(
            HmiJdbcRepository repository,
            HmiObjectStorage objectStorage,
            HmiIdGenerator idGenerator,
            HmiProperties properties,
            TransactionTemplate transactionTemplate,
            @Lazy HmiScreenService screenService) {
        this.repository = repository;
        this.objectStorage = objectStorage;
        this.idGenerator = idGenerator;
        this.properties = properties;
        this.transactionTemplate = transactionTemplate;
        this.screenService = screenService;
    }

    public HmiDtos.HmiBackgroundResponse upload(
            UUID screenId, UUID versionId, Integer expectedRevision, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new HmiException(HmiErrorCode.VALIDATION_FAILED, "file required", HttpStatus.BAD_REQUEST);
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new HmiException(HmiErrorCode.VALIDATION_FAILED, "Failed to read upload", HttpStatus.BAD_REQUEST);
        }
        if (bytes.length > properties.getMaxBackgroundBytes()) {
            throw new HmiException(HmiErrorCode.BACKGROUND_TOO_LARGE, "Background too large", HttpStatus.PAYLOAD_TOO_LARGE);
        }
        byte[] header = bytes.length >= 12 ? java.util.Arrays.copyOf(bytes, 12) : bytes;
        HmiImageSniffer.Format format = HmiImageSniffer.sniff(header);
        if (format == null) {
            throw new HmiException(
                    HmiErrorCode.BACKGROUND_UNSUPPORTED_MEDIA, "Unsupported media type", HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        String declared = file.getContentType();
        if (declared != null && !declared.isBlank() && !declared.equalsIgnoreCase(format.mediaType())) {
            throw new HmiException(
                    HmiErrorCode.BACKGROUND_UNSUPPORTED_MEDIA, "Content-Type mismatch", HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        HmiScreenRow screen = screenService.requireScreenForBackground(screenId);
        String newKey = S3HmiObjectStorage.backgroundKey(screen.siteId(), screen.lineId(), versionId, idGenerator.newId());
        objectStorage.putObject(newKey, bytes, format.mediaType());
        try {
            BackgroundTxResult result = transactionTemplate.execute(status -> {
                repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
                HmiVersionRow row = repository
                        .lockVersionForUpdate(screenId, versionId)
                        .orElseThrow(() -> new HmiException(
                                HmiErrorCode.VERSION_NOT_FOUND, "Version not found", HttpStatus.NOT_FOUND));
                if (row.status() != HmiVersionStatus.DRAFT) {
                    throw new HmiException(HmiErrorCode.VERSION_NOT_DRAFT, "Version is not draft", HttpStatus.CONFLICT);
                }
                if (expectedRevision != null && row.revision() != expectedRevision) {
                    throw new HmiException(HmiErrorCode.VERSION_CONFLICT, "Revision conflict", HttpStatus.CONFLICT);
                }
                String previousKey = row.backgroundObjectKey();
                int newRevision = row.revision() + 1;
                repository.updateDraftBackground(screenId, versionId, newRevision, newKey, format.mediaType());
                return new BackgroundTxResult(previousKey, newRevision, format.mediaType(), bytes.length);
            });
            if (result != null && result.previousKey() != null && !result.previousKey().equals(newKey)) {
                objectStorage.deleteQuietly(result.previousKey());
            }
            if (result == null) {
                throw new HmiException(HmiErrorCode.VALIDATION_FAILED, "Upload failed", HttpStatus.INTERNAL_SERVER_ERROR);
            }
            return new HmiDtos.HmiBackgroundResponse(result.contentType(), result.byteSize(), result.revision());
        } catch (RuntimeException ex) {
            objectStorage.deleteQuietly(newKey);
            throw ex;
        }
    }

    public HmiDtos.HmiBackgroundRemoveResponse remove(
            UUID screenId, UUID versionId, Integer expectedRevision) {
        HmiScreenRow screen = screenService.requireScreenForBackground(screenId);
        String removedKey = transactionTemplate.execute(status -> {
            repository.acquireLineAdvisoryLock(screen.siteId(), screen.lineId());
            HmiVersionRow row = repository
                    .lockVersionForUpdate(screenId, versionId)
                    .orElseThrow(() -> new HmiException(
                            HmiErrorCode.VERSION_NOT_FOUND, "Version not found", HttpStatus.NOT_FOUND));
            if (row.status() != HmiVersionStatus.DRAFT) {
                throw new HmiException(HmiErrorCode.VERSION_NOT_DRAFT, "Version is not draft", HttpStatus.CONFLICT);
            }
            if (expectedRevision != null && row.revision() != expectedRevision) {
                throw new HmiException(HmiErrorCode.VERSION_CONFLICT, "Revision conflict", HttpStatus.CONFLICT);
            }
            String previousKey = row.backgroundObjectKey();
            if (previousKey == null) {
                throw new HmiException(HmiErrorCode.BACKGROUND_NOT_FOUND, "No background", HttpStatus.NOT_FOUND);
            }
            int newRevision = row.revision() + 1;
            repository.clearDraftBackground(screenId, versionId, newRevision);
            return previousKey;
        });
        if (removedKey != null) {
            objectStorage.deleteQuietly(removedKey);
        }
        HmiVersionRow updated = repository
                .findVersion(screenId, versionId)
                .orElseThrow(() -> new HmiException(
                        HmiErrorCode.VERSION_NOT_FOUND, "Version not found", HttpStatus.NOT_FOUND));
        return new HmiDtos.HmiBackgroundRemoveResponse(updated.revision());
    }

    public HmiObjectStorage.StoredObject openBackground(UUID screenId, UUID versionId) {
        HmiVersionRow row = repository
                .findVersion(screenId, versionId)
                .orElseThrow(() -> new HmiException(
                        HmiErrorCode.VERSION_NOT_FOUND, "Version not found", HttpStatus.NOT_FOUND));
        if (row.backgroundObjectKey() == null) {
            throw new HmiException(HmiErrorCode.BACKGROUND_NOT_FOUND, "No background", HttpStatus.NOT_FOUND);
        }
        return objectStorage.openObject(row.backgroundObjectKey());
    }

    private record BackgroundTxResult(String previousKey, int revision, String contentType, long byteSize) {}
}