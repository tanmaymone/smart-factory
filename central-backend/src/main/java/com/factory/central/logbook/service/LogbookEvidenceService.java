package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.storage.LogbookObjectStorage;
import com.factory.central.logbook.storage.LogbookObjectStorage.ObjectMetadata;
import com.factory.central.logbook.storage.LogbookObjectStorage.StoredObject;
import jakarta.annotation.PostConstruct;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class LogbookEvidenceService {

    private static final Logger log = LoggerFactory.getLogger(LogbookEvidenceService.class);

    private final LogbookProperties logbookProperties;
    private final LogbookEvidenceImageProcessor imageProcessor;
    private final LogbookObjectStorage objectStorage;
    private final LogbookIdGenerator idGenerator;
    private Semaphore transcodeSemaphore;

    public LogbookEvidenceService(
            LogbookProperties logbookProperties,
            LogbookEvidenceImageProcessor imageProcessor,
            LogbookObjectStorage objectStorage,
            LogbookIdGenerator idGenerator) {
        this.logbookProperties = logbookProperties;
        this.imageProcessor = imageProcessor;
        this.objectStorage = objectStorage;
        this.idGenerator = idGenerator;
    }

    @PostConstruct
    void initSemaphore() {
        int permits = logbookProperties.getEvidence().getMaxConcurrentTranscodes();
        this.transcodeSemaphore = new Semaphore(permits, true);
    }

    public String processAndStore(String siteId, String lineId, UUID equipmentId, MultipartFile evidence) {
        if (evidence == null || evidence.isEmpty()) {
            return null;
        }
        LogbookProperties.Evidence cfg = logbookProperties.getEvidence();
        long maxBytes = cfg.getMaxUploadBytes();
        if (evidence.getSize() > maxBytes) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_FILE_TOO_LARGE,
                    "Evidence file exceeds maximum upload size",
                    HttpStatus.PAYLOAD_TOO_LARGE);
        }
        byte[] raw;
        try (InputStream in = evidence.getInputStream()) {
            raw = in.readAllBytes();
        } catch (IOException ex) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_IMAGE_CORRUPT,
                    "Failed to read evidence upload",
                    HttpStatus.BAD_REQUEST);
        }
        byte[] jpeg = transcodeBytes(raw, "evidence", maxBytes);
        return storeJpeg(siteId, lineId, equipmentId, jpeg);
    }

    public byte[] transcodeBytes(byte[] raw, String partName, long maxBytes) {
        validateMagic(raw, partName);
        boolean acquired = false;
        LogbookProperties.Evidence cfg = logbookProperties.getEvidence();
        try {
            acquired = transcodeSemaphore.tryAcquire(cfg.getTranscodeAcquireTimeoutMs(), TimeUnit.MILLISECONDS);
            if (!acquired) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_PROCESSOR_BUSY,
                        "Evidence processor is busy; retry later",
                        HttpStatus.SERVICE_UNAVAILABLE);
            }
            byte[] bounded;
            try (InputStream in = new ByteArrayInputStream(raw)) {
                bounded = imageProcessor.readBounded(in, maxBytes);
            } catch (IOException ex) {
                throw corrupt(partName);
            }
            try {
                return imageProcessor.transcodeToJpeg(bounded);
            } catch (RuntimeException ex) {
                throw corrupt(partName);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_PROCESSOR_BUSY,
                    "Evidence processor interrupted",
                    HttpStatus.SERVICE_UNAVAILABLE);
        } finally {
            if (acquired) {
                transcodeSemaphore.release();
            }
        }
    }

    public String storeJpeg(String siteId, String lineId, UUID equipmentId, byte[] jpeg) {
        String key = evidenceKey(siteId, lineId, equipmentId, idGenerator.newId());
        objectStorage.putObject(key, jpeg, MediaType.IMAGE_JPEG_VALUE);
        return key;
    }

    private static void validateMagic(byte[] raw, String partName) {
        if (raw == null || raw.length < 3) {
            throw fieldUnsupported(partName);
        }
        byte[] header = java.util.Arrays.copyOf(raw, Math.min(12, raw.length));
        if (LogbookEvidenceImageProcessor.sniffMagicBytes(header) == null) {
            throw fieldUnsupported(partName);
        }
    }

    private static LogbookException corrupt(String partName) {
        return new LogbookException(
                LogbookErrorCode.EVIDENCE_IMAGE_CORRUPT,
                "Evidence image is corrupt or truncated",
                HttpStatus.BAD_REQUEST,
                List.of(new com.factory.central.logbook.domain.LogbookErrorResponse.FieldErrorDetail(
                        partName, "corrupt image")));
    }

    private static LogbookException fieldUnsupported(String partName) {
        return new LogbookException(
                LogbookErrorCode.EVIDENCE_UNSUPPORTED_MEDIA_TYPE,
                "Evidence must be JPEG, PNG, or WebP",
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                List.of(new com.factory.central.logbook.domain.LogbookErrorResponse.FieldErrorDetail(
                        partName, "unsupported media type")));
    }

    public StoredObject openEvidence(String objectKey) {
        return openObjectByKey(objectKey);
    }

    public StoredObject openObjectByKey(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_NOT_FOUND, "No evidence for this reading", HttpStatus.NOT_FOUND);
        }
        return objectStorage.openObject(objectKey);
    }

    public ObjectMetadata statEvidence(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_NOT_FOUND, "No evidence for this reading", HttpStatus.NOT_FOUND);
        }
        return objectStorage.statObject(objectKey);
    }

    public void deleteQuietly(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        try {
            objectStorage.deleteObject(objectKey);
        } catch (Exception ex) {
            log.warn("Compensating delete failed for evidence key {}: {}", objectKey, ex.getMessage());
        }
    }

    private static String evidenceKey(String siteId, String lineId, UUID equipmentId, UUID objectId) {
        return "logbook/evidence/"
                + sanitizeSegment(siteId)
                + "/"
                + sanitizeSegment(lineId)
                + "/"
                + equipmentId
                + "/"
                + objectId
                + ".jpg";
    }

    private static String sanitizeSegment(String value) {
        if (value == null || value.isBlank()) {
            return "_";
        }
        return value.replace('/', '_').replace('\\', '_');
    }
}