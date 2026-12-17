package com.factory.central.logbook.service;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import org.springframework.util.MultiValueMap;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;

public final class LogbookReadingMultipartParts {

    private static final String EVIDENCE_PREFIX = "evidence:";

    private LogbookReadingMultipartParts() {}

    public record EvidenceUploadPart(String partName, String evidenceRef, byte[] body, long size) {}

    public record ParsedMultipart(String payloadJson, Map<String, EvidenceUploadPart> evidenceByRef) {}

    public static ParsedMultipart parse(HttpServletRequest request) {
        if (request instanceof MultipartHttpServletRequest multipartRequest) {
            return parseMultipartHttpRequest(multipartRequest);
        }
        Collection<Part> parts;
        try {
            parts = request.getParts();
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Multipart request is invalid", HttpStatus.BAD_REQUEST);
        }
        List<String> payloadBodies = new ArrayList<>();
        Map<String, List<EvidenceUploadPart>> evidenceLists = new LinkedHashMap<>();
        List<String> bareEvidenceParts = new ArrayList<>();
        for (Part part : parts) {
            String name = part.getName();
            if (name == null) {
                continue;
            }
            if ("payload".equals(name)) {
                payloadBodies.add(readPartUtf8(part));
            } else if ("evidence".equals(name)) {
                bareEvidenceParts.add(name);
            } else if (name.startsWith(EVIDENCE_PREFIX)) {
                String ref = name.substring(EVIDENCE_PREFIX.length());
                evidenceLists
                        .computeIfAbsent(ref, k -> new ArrayList<>())
                        .add(readEvidencePart(name, ref, part));
            } else if (name.startsWith("evidence")) {
                bareEvidenceParts.add(name);
            }
        }
        if (payloadBodies.size() != 1) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Multipart payload must contain exactly one payload part",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("payload", "exactly one required")));
        }
        if (!bareEvidenceParts.isEmpty()) {
            String partName = bareEvidenceParts.getFirst();
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                    "Unmapped evidence part",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(partName, "not referenced by any entry")));
        }
        return new ParsedMultipart(payloadBodies.getFirst(), Map.copyOf(dedupeEvidenceLists(evidenceLists)));
    }

    private static ParsedMultipart parseMultipartHttpRequest(MultipartHttpServletRequest request) {
        validateMultipartFileMap(request.getMultiFileMap());
        String payloadJson = readPayloadJson(request);
        List<String> bareEvidenceParts = new ArrayList<>();
        Map<String, List<EvidenceUploadPart>> evidenceLists = new LinkedHashMap<>();
        try {
            mergeEvidencePartsFromServlet(request.getParts(), evidenceLists, bareEvidenceParts);
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Multipart request is invalid", HttpStatus.BAD_REQUEST);
        }
        mergeEvidenceFromMultipartFileMap(request.getMultiFileMap(), evidenceLists, bareEvidenceParts);
        if (!bareEvidenceParts.isEmpty()) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                    "Unmapped evidence part",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(bareEvidenceParts.getFirst(), "not referenced")));
        }
        Map<String, EvidenceUploadPart> evidenceByRef = dedupeEvidenceLists(evidenceLists);
        return new ParsedMultipart(payloadJson, Map.copyOf(evidenceByRef));
    }

    private static void validateMultipartFileMap(MultiValueMap<String, MultipartFile> multiFileMap) {
        List<MultipartFile> payloadFiles = multiFileMap.getOrDefault("payload", List.of());
        if (payloadFiles.size() > 1) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Multipart payload must contain exactly one payload part",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("payload", "exactly one required")));
        }
        for (Map.Entry<String, List<MultipartFile>> entry : multiFileMap.entrySet()) {
            String name = entry.getKey();
            if (name != null && name.startsWith(EVIDENCE_PREFIX) && entry.getValue().size() > 1) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                        "Duplicate evidence part",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(name, "duplicate part name")));
            }
        }
    }

    private static void mergeEvidenceFromMultipartFileMap(
            MultiValueMap<String, MultipartFile> multiFileMap,
            Map<String, List<EvidenceUploadPart>> evidenceLists,
            List<String> bareEvidenceParts) {
        for (Map.Entry<String, List<MultipartFile>> entry : multiFileMap.entrySet()) {
            String name = entry.getKey();
            if (name == null || "payload".equals(name)) {
                continue;
            }
            List<MultipartFile> files = entry.getValue();
            if (files == null || files.isEmpty()) {
                continue;
            }
            if ("evidence".equals(name) || (name.startsWith("evidence") && !name.startsWith(EVIDENCE_PREFIX))) {
                bareEvidenceParts.add(name);
                continue;
            }
            if (!name.startsWith(EVIDENCE_PREFIX)) {
                continue;
            }
            String ref = name.substring(EVIDENCE_PREFIX.length());
            if (evidenceLists.containsKey(ref) && !evidenceLists.get(ref).isEmpty()) {
                continue;
            }
            if (files.size() > 1) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                        "Duplicate evidence part",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(name, "duplicate part name")));
            }
            MultipartFile file = files.getFirst();
            if (file == null) {
                bareEvidenceParts.add(name);
                continue;
            }
            boolean hasFilename = file.getOriginalFilename() != null && !file.getOriginalFilename().isBlank();
            if (file.isEmpty() && !hasFilename) {
                bareEvidenceParts.add(name);
                continue;
            }
            evidenceLists
                    .computeIfAbsent(ref, k -> new ArrayList<>())
                    .add(readEvidenceMultipart(name, ref, file));
        }
    }

    private static void mergeEvidencePartsFromServlet(
            Collection<Part> parts,
            Map<String, List<EvidenceUploadPart>> evidenceLists,
            List<String> bareEvidenceParts) {
        for (Part part : parts) {
            String name = part.getName();
            if (name == null || "payload".equals(name)) {
                continue;
            }
            if ("evidence".equals(name) || (name.startsWith("evidence") && !name.startsWith(EVIDENCE_PREFIX))) {
                bareEvidenceParts.add(name);
                continue;
            }
            if (!name.startsWith(EVIDENCE_PREFIX)) {
                continue;
            }
            String ref = name.substring(EVIDENCE_PREFIX.length());
            evidenceLists
                    .computeIfAbsent(ref, k -> new ArrayList<>())
                    .add(readEvidencePart(name, ref, part));
        }
    }

    private static Map<String, EvidenceUploadPart> dedupeEvidenceLists(Map<String, List<EvidenceUploadPart>> evidenceLists) {
        Map<String, EvidenceUploadPart> evidenceByRef = new HashMap<>();
        for (Map.Entry<String, List<EvidenceUploadPart>> entry : evidenceLists.entrySet()) {
            List<EvidenceUploadPart> list = entry.getValue();
            if (list.size() > 1) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                        "Duplicate evidence part",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(
                                list.getFirst().partName(), "duplicate part name")));
            }
            evidenceByRef.put(entry.getKey(), list.getFirst());
        }
        return evidenceByRef;
    }

    private static String readPayloadJson(MultipartHttpServletRequest request) {
        MultipartFile payloadPart = request.getFile("payload");
        if (payloadPart != null) {
            try {
                return new String(payloadPart.getBytes(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new LogbookException(
                        LogbookErrorCode.VALIDATION_FAILED, "Failed to read payload part", HttpStatus.BAD_REQUEST);
            }
        }
        List<String> payloadBodies = new ArrayList<>();
        try {
            for (Part part : request.getParts()) {
                if ("payload".equals(part.getName())) {
                    payloadBodies.add(readPartUtf8(part));
                }
            }
        } catch (Exception ex) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Multipart request is invalid", HttpStatus.BAD_REQUEST);
        }
        if (payloadBodies.size() != 1) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Multipart payload must contain exactly one payload part",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("payload", "exactly one required")));
        }
        return payloadBodies.getFirst();
    }

    private static EvidenceUploadPart readEvidenceMultipart(String partName, String ref, MultipartFile file) {
        byte[] body;
        try {
            body = file.getBytes();
        } catch (IOException ex) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_IMAGE_CORRUPT,
                    "Failed to read evidence upload",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(partName, "read failed")));
        }
        long size = file.getSize() >= 0 ? file.getSize() : body.length;
        return new EvidenceUploadPart(partName, ref, body, size);
    }

    private static EvidenceUploadPart readEvidencePart(String partName, String ref, Part part) {
        String fileName = part.getSubmittedFileName();
        byte[] body;
        try (InputStream in = part.getInputStream()) {
            body = in.readAllBytes();
        } catch (IOException ex) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_IMAGE_CORRUPT,
                    "Failed to read evidence upload",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(partName, "read failed")));
        }
        long size = part.getSize() >= 0 ? part.getSize() : body.length;
        return new EvidenceUploadPart(partName, ref, body, size);
    }

    private static String readPartUtf8(Part part) {
        try (InputStream in = part.getInputStream()) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED, "Failed to read payload part", HttpStatus.BAD_REQUEST);
        }
    }
}