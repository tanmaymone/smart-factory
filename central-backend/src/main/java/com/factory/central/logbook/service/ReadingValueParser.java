package com.factory.central.logbook.service;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class ReadingValueParser {

    public Double deriveNumericOrNull(String valueText, String fieldName) {
        String trimmed = valueText == null ? "" : valueText.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            BigDecimal decimal = new BigDecimal(trimmed);
            double value = decimal.doubleValue();
            if (!Double.isFinite(value)) {
                throw numericError(fieldName);
            }
            if (decimal.compareTo(BigDecimal.valueOf(value)) != 0
                    && Double.isInfinite(decimal.doubleValue())) {
                throw numericError(fieldName);
            }
            return value;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public Double requireFiniteNumeric(String valueText, String fieldName) {
        String trimmed = valueText == null ? "" : valueText.trim();
        if (trimmed.equalsIgnoreCase("NaN")
                || trimmed.equalsIgnoreCase("Infinity")
                || trimmed.equalsIgnoreCase("-Infinity")
                || trimmed.equalsIgnoreCase("Inf")
                || trimmed.equalsIgnoreCase("-Inf")) {
            throw numericError(fieldName);
        }
        Double numeric = deriveNumericOrNull(trimmed, fieldName);
        if (numeric == null) {
            return null;
        }
        if (!Double.isFinite(numeric)) {
            throw numericError(fieldName);
        }
        return numeric;
    }

    private static LogbookException numericError(String fieldName) {
        return new LogbookException(
                LogbookErrorCode.INVALID_NUMERIC_VALUE,
                "Reading value must be a finite number",
                HttpStatus.UNPROCESSABLE_ENTITY,
                java.util.List.of(new LogbookErrorResponse.FieldErrorDetail(fieldName, "NaN and Infinity are not permitted")));
    }
}