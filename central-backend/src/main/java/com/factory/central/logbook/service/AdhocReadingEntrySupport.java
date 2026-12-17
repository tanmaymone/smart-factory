package com.factory.central.logbook.service;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.domain.LogbookParameter;
import com.factory.central.logbook.web.dto.LogbookReadingDtos.SubmitRoundReadingsRequest.ReadingEntryInput;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;

final class AdhocReadingEntrySupport {

    private AdhocReadingEntrySupport() {}

    static String parameterIdentity(UUID parameterId, String adhocNameLower) {
        if (parameterId != null) {
            return "p:" + parameterId;
        }
        return "a:" + adhocNameLower;
    }

    static String parameterIdentityFromReading(UUID parameterId, String adhocName) {
        if (parameterId != null) {
            return "p:" + parameterId;
        }
        if (adhocName == null || adhocName.isBlank()) {
            return "";
        }
        return "a:" + adhocName.strip().toLowerCase(Locale.ROOT);
    }

    static NormalizedEntry normalizeEntry(ReadingEntryInput raw, int index) {
        rejectIsoControls(raw.adhocName(), "entries[" + index + "].adhocName");
        rejectIsoControls(raw.adhocUnit(), "entries[" + index + "].adhocUnit");
        String adhocName = blankToNull(stripOrNull(raw.adhocName()));
        String adhocUnit = blankToNull(stripOrNull(raw.adhocUnit()));
        return new NormalizedEntry(raw.parameterId(), adhocName, adhocUnit, raw.valueText(), raw.evidenceRef());
    }

    static List<PreparedReadingEntry> prepareEntries(
            List<ReadingEntryInput> entries,
            Map<UUID, LogbookParameter> parameterById,
            ReadingValueParser valueParser,
            int maxAdhocPerSubmission) {
        Set<UUID> seenParameterIds = new HashSet<>();
        Set<String> seenAdhocNames = new HashSet<>();
        List<PreparedReadingEntry> out = new ArrayList<>();
        int adhocCount = 0;
        int index = 0;
        for (ReadingEntryInput raw : entries) {
            index++;
            NormalizedEntry entry = normalizeEntry(raw, index);
            String fieldPrefix = "entries[" + index + "]";
            boolean hasParam = entry.parameterId() != null;
            boolean hasAdhocName = entry.adhocName() != null;
            boolean hasAdhocUnit = entry.adhocUnit() != null;
            if (hasParam && (hasAdhocName || hasAdhocUnit)) {
                throw validation(fieldPrefix, "cannot combine parameterId with ad-hoc fields");
            }
            if (hasAdhocUnit && !hasAdhocName) {
                throw validation(fieldPrefix + ".adhocUnit", "adhocUnit requires adhocName");
            }
            String valueText = entry.valueText() == null ? "" : entry.valueText().trim();
            if (valueText.isEmpty()) {
                continue;
            }
            if (!hasParam && !hasAdhocName) {
                throw validation(fieldPrefix, "parameterId or adhocName is required when valueText is set");
            }
            if (hasParam) {
                if (!seenParameterIds.add(entry.parameterId())) {
                    throw validation("entries", "duplicate parameterId in submission");
                }
                LogbookParameter parameter = parameterById.get(entry.parameterId());
                if (parameter == null) {
                    throw new LogbookException(
                            LogbookErrorCode.PARAMETER_NOT_FOUND, "Logbook parameter not found", HttpStatus.NOT_FOUND);
                }
                if (!parameter.isActive()) {
                    throw new LogbookException(
                            LogbookErrorCode.PARAMETER_INACTIVE,
                            "Logbook parameter is inactive",
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            List.of(new LogbookErrorResponse.FieldErrorDetail(
                                    fieldPrefix + ".parameterId", "parameter must be active")));
                }
                String valueField = fieldPrefix + ".valueText";
                Double numeric = valueParser.requireFiniteNumeric(valueText, valueField);
                out.add(PreparedReadingEntry.registered(
                        entry.parameterId(), valueText, numeric, entry.evidenceRef(), fieldPrefix));
            } else {
                adhocCount++;
                if (adhocCount > maxAdhocPerSubmission) {
                    throw new LogbookException(
                            LogbookErrorCode.ADHOC_PARAMETER_LIMIT_EXCEEDED,
                            "Too many ad-hoc parameters in one submission",
                            HttpStatus.UNPROCESSABLE_ENTITY,
                            List.of(new LogbookErrorResponse.FieldErrorDetail("entries", "exceeds ad-hoc limit")));
                }
                String identityKey = entry.adhocName().toLowerCase(Locale.ROOT);
                if (!seenAdhocNames.add(identityKey)) {
                    throw validation("entries", "duplicate ad-hoc parameter name in submission");
                }
                for (LogbookParameter catalog : parameterById.values()) {
                    if (catalog.getName() != null
                            && catalog.getName().strip().toLowerCase(Locale.ROOT).equals(identityKey)) {
                        throw new LogbookException(
                                LogbookErrorCode.ADHOC_NAME_MATCHES_CATALOG,
                                "Ad-hoc name matches a catalog parameter on this equipment",
                                HttpStatus.UNPROCESSABLE_ENTITY,
                                List.of(new LogbookErrorResponse.FieldErrorDetail(
                                        fieldPrefix + ".adhocName", "use the catalog parameter instead")));
                    }
                }
                String valueField = fieldPrefix + ".valueText";
                Double numeric = valueParser.requireFiniteNumeric(valueText, valueField);
                out.add(PreparedReadingEntry.unregistered(
                        entry.adhocName(), entry.adhocUnit(), valueText, numeric, entry.evidenceRef(), fieldPrefix));
            }
        }
        return out;
    }

    private static void rejectIsoControls(String raw, String field) {
        if (raw == null) {
            return;
        }
        for (int i = 0; i < raw.length(); i++) {
            if (Character.isISOControl(raw.charAt(i))) {
                throw validation(field, "control characters are not permitted");
            }
        }
    }

    private static String stripOrNull(String raw) {
        return raw == null ? null : raw.strip();
    }

    private static String blankToNull(String stripped) {
        if (stripped == null || stripped.isEmpty()) {
            return null;
        }
        return stripped;
    }

    private static LogbookException validation(String field, String message) {
        return new LogbookException(
                LogbookErrorCode.VALIDATION_FAILED,
                "Request validation failed",
                HttpStatus.BAD_REQUEST,
                List.of(new LogbookErrorResponse.FieldErrorDetail(field, message)));
    }

    record NormalizedEntry(
            UUID parameterId, String adhocName, String adhocUnit, String valueText, String evidenceRef) {}

    record PreparedReadingEntry(
            UUID parameterId,
            String adhocName,
            String adhocUnit,
            String valueText,
            Double valueNumeric,
            String identityKey,
            String evidenceRef,
            String entryFieldPrefix) {

        static PreparedReadingEntry registered(
                UUID parameterId, String valueText, Double valueNumeric, String evidenceRef, String entryFieldPrefix) {
            return new PreparedReadingEntry(
                    parameterId,
                    null,
                    null,
                    valueText,
                    valueNumeric,
                    AdhocReadingEntrySupport.parameterIdentity(parameterId, null),
                    evidenceRef,
                    entryFieldPrefix);
        }

        static PreparedReadingEntry unregistered(
                String adhocName,
                String adhocUnit,
                String valueText,
                Double valueNumeric,
                String evidenceRef,
                String entryFieldPrefix) {
            return new PreparedReadingEntry(
                    null,
                    adhocName,
                    adhocUnit,
                    valueText,
                    valueNumeric,
                    AdhocReadingEntrySupport.parameterIdentity(
                            null, adhocName.toLowerCase(Locale.ROOT)),
                    evidenceRef,
                    entryFieldPrefix);
        }

        boolean isUnregistered() {
            return parameterId == null;
        }
    }
}