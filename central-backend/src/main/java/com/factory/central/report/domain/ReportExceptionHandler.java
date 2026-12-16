package com.factory.central.report.domain;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice(basePackages = "com.factory.central.report.web")
public class ReportExceptionHandler {

    @ExceptionHandler(ReportException.class)
    public ResponseEntity<ReportErrorResponse> handle(ReportException ex) {
        return ResponseEntity.status(ex.status())
                .body(new ReportErrorResponse(ex.code(), ex.getMessage(), ex.fieldErrors()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ReportErrorResponse> handleMaxUpload(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(new ReportErrorResponse(ReportErrorCode.LOGO_TOO_LARGE, "Logo too large", java.util.List.of()));
    }
}