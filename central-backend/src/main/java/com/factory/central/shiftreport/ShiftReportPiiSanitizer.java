package com.factory.central.shiftreport;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class ShiftReportPiiSanitizer {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern ACTOR = Pattern.compile("(?i)actor\\s*:\\s*[^\\s,;]+");
    private static final Pattern PHONE = Pattern.compile("\\b\\d{3}[-.]?\\d{3}[-.]?\\d{4}\\b");

    public String scrub(String input) {
        if (input == null || input.isBlank()) {
            return input;
        }
        String s = EMAIL.matcher(input).replaceAll("[REDACTED]");
        s = ACTOR.matcher(s).replaceAll("actor:[REDACTED]");
        return PHONE.matcher(s).replaceAll("[REDACTED]");
    }
}