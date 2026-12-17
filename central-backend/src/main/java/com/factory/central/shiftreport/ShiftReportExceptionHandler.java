package com.factory.central.shiftreport;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = ShiftReportController.class)
public class ShiftReportExceptionHandler {

    @ExceptionHandler(ShiftReportException.class)
    public ResponseEntity<ShiftReportErrorResponse> handle(ShiftReportException ex) {
        return ResponseEntity.status(ex.status())
                .body(new ShiftReportErrorResponse(ex.code(), ex.getMessage(), ex.fieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ShiftReportErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        var errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ShiftReportErrorResponse.FieldErrorDetail(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return ResponseEntity.badRequest()
                .body(new ShiftReportErrorResponse(
                        ShiftReportErrorCode.VALIDATION_FAILED, "Validation failed", errors));
    }
}