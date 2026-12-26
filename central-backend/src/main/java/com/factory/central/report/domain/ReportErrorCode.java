package com.factory.central.report.domain;

public final class ReportErrorCode {

    private ReportErrorCode() {}

    public static final String VALIDATION_FAILED = "REPORT_VALIDATION_FAILED";
    public static final String LOGO_INVALID = "REPORT_LOGO_INVALID";
    public static final String LOGO_TOO_LARGE = "REPORT_LOGO_TOO_LARGE";
    public static final String LOGO_UNSUPPORTED_MEDIA = "REPORT_LOGO_UNSUPPORTED_MEDIA";
    public static final String LOGO_NOT_FOUND = "REPORT_LOGO_NOT_FOUND";
    public static final String SITE_NOT_FOUND = "REPORT_SITE_NOT_FOUND";
    public static final String LINE_NOT_FOUND = "REPORT_LINE_NOT_FOUND";
    public static final String AREA_NOT_FOUND = "REPORT_AREA_NOT_FOUND";
    public static final String FORMAT_NOT_FOUND = "REPORT_FORMAT_NOT_FOUND";
    public static final String VERSION_NOT_FOUND = "REPORT_VERSION_NOT_FOUND";
    public static final String FORMAT_NOT_PUBLISHED = "REPORT_FORMAT_NOT_PUBLISHED";
    public static final String VERSION_IMMUTABLE = "REPORT_VERSION_IMMUTABLE";
    public static final String VERSION_NOT_DRAFT = "REPORT_VERSION_NOT_DRAFT";
    public static final String DRAFT_EXISTS = "REPORT_DRAFT_EXISTS";
    public static final String PUBLISH_CONFLICT = "REPORT_PUBLISH_CONFLICT";
    public static final String VERSION_CONFLICT = "REPORT_VERSION_CONFLICT";
    public static final String RANGE_INVALID = "REPORT_RANGE_INVALID";
    public static final String RANGE_TOO_WIDE = "REPORT_RANGE_TOO_WIDE";
    public static final String BUCKET_CAP_EXCEEDED = "REPORT_BUCKET_CAP_EXCEEDED";
    public static final String INTERVAL_INVALID = "REPORT_INTERVAL_INVALID";
    public static final String ROW_CAP_EXCEEDED = "REPORT_ROW_CAP_EXCEEDED";
    public static final String COLUMN_CAP_EXCEEDED = "REPORT_COLUMN_CAP_EXCEEDED";
    public static final String SCOPE_MISMATCH = "REPORT_SCOPE_MISMATCH";
    public static final String TAG_NOT_IN_AREA = "REPORT_TAG_NOT_IN_AREA";
    public static final String PARAMETER_NOT_IN_AREA = "REPORT_PARAMETER_NOT_IN_AREA";
    public static final String TAG_NOT_ACTIVE = "REPORT_TAG_NOT_ACTIVE";
    public static final String FORMAT_INVALID = "REPORT_FORMAT_INVALID";
    public static final String STORAGE_UNAVAILABLE = "REPORT_STORAGE_UNAVAILABLE";
    public static final String EXPORT_BUSY = "EXPORT_BUSY";
    public static final String QUERY_TIMEOUT = "QUERY_TIMEOUT";
}