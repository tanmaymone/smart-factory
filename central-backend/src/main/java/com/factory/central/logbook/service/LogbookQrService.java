package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookArea;
import com.factory.central.logbook.domain.LogbookEquipment;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.persistence.LogbookAreaRepository;
import com.factory.central.logbook.persistence.LogbookEquipmentRepository;
import com.factory.central.registry.RegistryScopeLookup;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.io.ByteArrayOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LogbookQrService {

    private final LogbookEquipmentRepository equipmentRepository;
    private final LogbookAreaRepository areaRepository;
    private final RegistryScopeLookup scopeLookup;
    private final LogbookProperties properties;

    public LogbookQrService(
            LogbookEquipmentRepository equipmentRepository,
            LogbookAreaRepository areaRepository,
            RegistryScopeLookup scopeLookup,
            LogbookProperties properties) {
        this.equipmentRepository = equipmentRepository;
        this.areaRepository = areaRepository;
        this.scopeLookup = scopeLookup;
        this.properties = properties;
    }

    public record QrTarget(
            UUID equipmentId,
            String siteId,
            String lineId,
            String areaName,
            String businessId,
            UUID qrToken,
            String qrUrl) {}

    @Transactional(readOnly = true)
    public QrTarget loadEquipmentQrTarget(UUID equipmentUuid) {
        LogbookEquipment equipment = equipmentRepository
                .findById(equipmentUuid)
                .filter(LogbookEquipment::isActive)
                .orElseThrow(() -> new LogbookException(
                        LogbookErrorCode.EQUIPMENT_NOT_FOUND,
                        "Logbook equipment not found",
                        HttpStatus.NOT_FOUND));
        String areaName = resolveAreaName(equipment.getAreaId());
        return toTarget(equipment, areaName);
    }

    @Transactional(readOnly = true)
    public List<QrTarget> loadBatchQrTargets(String siteId, String lineId, String area) {
        String normalizedSite = requireNonBlank(siteId, "siteId");
        String normalizedLine = blankToNull(lineId);
        if (normalizedLine != null) {
            scopeLookup
                    .findLine(normalizedSite, normalizedLine)
                    .orElseThrow(() -> new LogbookException(
                            LogbookErrorCode.LINE_NOT_FOUND,
                            "Line not found: " + normalizedSite + "/" + normalizedLine,
                            HttpStatus.NOT_FOUND));
        }
        String areaFilter = blankToNull(area);
        List<LogbookEquipment> equipment =
                equipmentRepository.findScoped(normalizedSite, normalizedLine, true);
        Map<UUID, String> areaNames = loadAreaNames(equipment);
        List<QrTarget> targets = new ArrayList<>();
        for (LogbookEquipment row : equipment) {
            if (!row.isActive()) {
                continue;
            }
            String areaName = row.getAreaId() == null ? "" : nullToEmpty(areaNames.get(row.getAreaId()));
            if (areaFilter != null && !areaFilter.equalsIgnoreCase(areaName)) {
                continue;
            }
            targets.add(toTarget(row, areaName.isEmpty() ? null : areaName));
        }
        targets.sort(Comparator.comparing(QrTarget::lineId)
                .thenComparing(t -> nullToEmpty(t.areaName()))
                .thenComparing(QrTarget::businessId)
                .thenComparing(QrTarget::equipmentId));
        if (targets.isEmpty()) {
            throw new LogbookException(
                    LogbookErrorCode.QR_BATCH_EMPTY,
                    "No active equipment matches the batch QR criteria",
                    HttpStatus.NOT_FOUND);
        }
        int max = properties.getQr().getBatchMaxCount();
        if (targets.size() > max) {
            throw new LogbookException(
                    LogbookErrorCode.QR_BATCH_LIMIT_EXCEEDED,
                    "Batch QR count " + targets.size() + " exceeds limit of " + max,
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(
                            "batch", "reduce scope using lineId or area, or raise batch-max-count")));
        }
        return List.copyOf(targets);
    }

    public byte[] renderPng(String qrUrl) {
        try {
            int size = properties.getQr().getSizePx();
            BitMatrix matrix = new QRCodeWriter().encode(qrUrl, BarcodeFormat.QR_CODE, size, size);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.QR_GENERATION_FAILED,
                    "Failed to generate QR image",
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    public void writeBatchZip(List<QrTarget> targets, OutputStream outputStream) throws IOException {
        OutputStream sink = new FilterOutputStream(outputStream) {
            @Override
            public void close() throws IOException {
                flush();
            }
        };
        try (ZipOutputStream zip = new ZipOutputStream(sink)) {
            for (QrTarget target : targets) {
                byte[] png = renderPng(target.qrUrl());
                ZipEntry entry = new ZipEntry(zipEntryName(target));
                zip.putNextEntry(entry);
                zip.write(png);
                zip.closeEntry();
            }
        }
    }

    static String zipEntryName(QrTarget target) {
        String line = safeFilenameSegment(target.lineId());
        String rawArea = nullToEmpty(target.areaName()).trim();
        String area = rawArea.isEmpty() ? "no-area" : safeFilenameSegment(rawArea);
        String business = safeFilenameSegment(target.businessId());
        String shortId = target.equipmentId().toString().substring(0, 8);
        return line + "/" + area + "/" + business + "_" + shortId + ".png";
    }

    static String safeFilenameSegment(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        return value.trim().replaceAll("[^A-Za-z0-9._-]", "_");
    }

    private QrTarget toTarget(LogbookEquipment equipment, String areaName) {
        return new QrTarget(
                equipment.getId(),
                equipment.getSiteId(),
                equipment.getLineId(),
                areaName,
                equipment.getBusinessId(),
                equipment.getQrToken(),
                qrUrl(equipment.getQrToken()));
    }

    private String qrUrl(UUID qrToken) {
        String base = properties.getPublicBaseUrl();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/round/scan/" + qrToken;
    }

    private Map<UUID, String> loadAreaNames(List<LogbookEquipment> equipment) {
        Map<UUID, String> names = new HashMap<>();
        for (LogbookEquipment row : equipment) {
            if (row.getAreaId() != null) {
                areaRepository.findById(row.getAreaId()).ifPresent(a -> names.put(a.getId(), a.getName()));
            }
        }
        return names;
    }

    private String resolveAreaName(UUID areaId) {
        if (areaId == null) {
            return null;
        }
        return areaRepository.findById(areaId).map(LogbookArea::getName).orElse(null);
    }

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Request validation failed",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(field, "must not be blank")));
        }
        return value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    public static String batchZipFilename(String siteId, String lineId, String area) {
        String site = safeFilenameSegment(siteId);
        StringBuilder name = new StringBuilder("qr-").append(site);
        if (lineId != null && !lineId.isBlank()) {
            name.append("-").append(safeFilenameSegment(lineId));
        }
        if (area != null && !area.isBlank()) {
            name.append("-").append(safeFilenameSegment(area));
        }
        return name.append(".zip").toString().toLowerCase(Locale.ROOT);
    }

    public static String equipmentPngFilename(String businessId) {
        return "qr-" + safeFilenameSegment(businessId) + ".png";
    }
}