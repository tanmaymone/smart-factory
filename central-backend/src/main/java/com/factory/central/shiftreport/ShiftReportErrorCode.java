package com.factory.central.shiftreport;

public final class ShiftReportErrorCode {

    public static final String VALIDATION_FAILED = "VALIDATION_FAILED";
    public static final String SHIFT_SCHEDULE_NOT_FOUND = "SHIFT_SCHEDULE_NOT_FOUND";
    public static final String SHIFT_RECIPIENT_NOT_FOUND = "SHIFT_RECIPIENT_NOT_FOUND";
    public static final String SHIFT_RUN_NOT_FOUND = "SHIFT_RUN_NOT_FOUND";
    public static final String SHIFT_WINDOW_ALREADY_CLAIMED = "SHIFT_WINDOW_ALREADY_CLAIMED";
    public static final String SHIFT_RECIPIENT_EXISTS = "SHIFT_RECIPIENT_EXISTS";
    public static final String SHIFT_SCHEDULE_NAME_EXISTS = "SHIFT_SCHEDULE_NAME_EXISTS";
    public static final String SHIFT_TIMEZONE_INVALID = "SHIFT_TIMEZONE_INVALID";
    public static final String SHIFT_WINDOW_INVALID = "SHIFT_WINDOW_INVALID";
    public static final String SHIFT_SCOPE_NOT_LIVE = "SHIFT_SCOPE_NOT_LIVE";
    public static final String SHIFT_RECIPIENT_INVALID = "SHIFT_RECIPIENT_INVALID";
    public static final String SHIFT_NO_ENABLED_RECIPIENTS = "SHIFT_NO_ENABLED_RECIPIENTS";
    public static final String SHIFT_REPORTS_DISABLED = "SHIFT_REPORTS_DISABLED";
    public static final String EXPORT_BUSY = "EXPORT_BUSY";
    public static final String QUERY_TIMEOUT = "QUERY_TIMEOUT";

    private ShiftReportErrorCode() {}
}