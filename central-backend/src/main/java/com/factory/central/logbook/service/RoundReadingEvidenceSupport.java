package com.factory.central.logbook.service;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.service.AdhocReadingEntrySupport.PreparedReadingEntry;
import com.factory.central.logbook.service.LogbookReadingMultipartParts.EvidenceUploadPart;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

public final class RoundReadingEvidenceSupport {

    private static final Pattern EVIDENCE_REF_PATTERN = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$");

    private RoundReadingEvidenceSupport() {}

    public static void rejectJsonSubmit() {
        throw new LogbookException(
                LogbookErrorCode.EVIDENCE_REQUIRED,
                "Photo evidence is required for round readings",
                HttpStatus.UNPROCESSABLE_ENTITY,
                List.of(new LogbookErrorResponse.FieldErrorDetail("evidence", "multipart photo required")));
    }

    static void validateEvidenceRefsAfterPreflight(
            SubmitRoundReadingsRequest request,
            List<PreparedReadingEntry> prepared,
            Set<String> existingIdentities,
            Map<String, EvidenceUploadPart> evidenceByRef,
            long maxUploadBytesPerFile,
            long maxTotalUploadBytes) {
        validateUnreferencedParts(request, evidenceByRef);
        long totalBytes = 0;
        for (EvidenceUploadPart part : evidenceByRef.values()) {
            totalBytes += part.size();
        }
        if (totalBytes > maxTotalUploadBytes) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_FILE_TOO_LARGE,
                    "Total evidence upload exceeds maximum size",
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    List.of(new LogbookErrorResponse.FieldErrorDetail("evidence", "total size exceeded")));
        }
        for (int i = 0; i < request.entries().size(); i++) {
            var raw = request.entries().get(i);
            String ref = raw.evidenceRef();
            if (ref != null && !ref.isBlank()) {
                String field = "entries[" + (i + 1) + "].evidenceRef";
                validateRefPattern(ref.strip(), field);
            }
        }
        for (PreparedReadingEntry entry : prepared) {
            boolean isNew = !existingIdentities.contains(entry.identityKey());
            if (!isNew) {
                continue;
            }
            String field = entry.entryFieldPrefix() + ".evidenceRef";
            String ref = entry.evidenceRef();
            if (ref == null || ref.isBlank()) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REQUIRED,
                        "Evidence reference required",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(field, "required")));
            }
            ref = ref.strip();
            validateRefPattern(ref, field);
            EvidenceUploadPart part = evidenceByRef.get(ref);
            if (part == null) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                        "No evidence part for reference",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(field, "missing evidence:" + ref)));
            }
            if (part.body().length == 0) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REQUIRED,
                        "Evidence file is empty",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(part.partName(), "empty file")));
            }
            if (part.size() > maxUploadBytesPerFile) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_FILE_TOO_LARGE,
                        "Evidence file exceeds maximum upload size",
                        HttpStatus.PAYLOAD_TOO_LARGE,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(part.partName(), "too large")));
            }
        }
    }

    private static void validateUnreferencedParts(
            SubmitRoundReadingsRequest request, Map<String, EvidenceUploadPart> evidenceByRef) {
        Set<String> referenced = new HashSet<>();
        for (var raw : request.entries()) {
            if (raw.evidenceRef() != null && !raw.evidenceRef().isBlank()) {
                referenced.add(raw.evidenceRef().strip());
            }
        }
        for (String ref : evidenceByRef.keySet()) {
            if (!referenced.contains(ref)) {
                EvidenceUploadPart part = evidenceByRef.get(ref);
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                        "Unreferenced evidence part",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(
                                part.partName(), "not referenced by any entry")));
            }
        }
        for (int i = 0; i < request.entries().size(); i++) {
            var raw = request.entries().get(i);
            String ref = raw.evidenceRef();
            if (ref == null || ref.isBlank()) {
                continue;
            }
            ref = ref.strip();
            if (!evidenceByRef.containsKey(ref)) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_REF_UNKNOWN,
                        "No evidence part for reference",
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        List.of(new LogbookErrorResponse.FieldErrorDetail(
                                "entries[" + (i + 1) + "].evidenceRef", "missing evidence:" + ref)));
            }
        }
    }

    private static void validateRefPattern(String ref, String field) {
        if (!EVIDENCE_REF_PATTERN.matcher(ref).matches()) {
            throw new LogbookException(
                    LogbookErrorCode.VALIDATION_FAILED,
                    "Invalid evidence reference",
                    HttpStatus.BAD_REQUEST,
                    List.of(new LogbookErrorResponse.FieldErrorDetail(field, "invalid format")));
        }
    }

    static String resolveRefForInsert(PreparedReadingEntry entry, Set<String> existingIdentities) {
        if (existingIdentities.contains(entry.identityKey())) {
            return null;
        }
        String ref = entry.evidenceRef();
        return ref == null ? null : ref.strip();
    }

    static String evidenceRefKey(PreparedReadingEntry entry) {
        if (entry.evidenceRef() == null || entry.evidenceRef().isBlank()) {
            return "";
        }
        return entry.evidenceRef().strip();
    }
}