package com.factory.central.logbook.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.factory.central.logbook.domain.LogbookErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Tag("SF-M53")
class LogbookExceptionHandlerUploadRoutingTest {

    private final LogbookExceptionHandler handler = new LogbookExceptionHandler();

    @Test
    void sfM5304ReadingsPathMapsToEvidenceFileTooLarge() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/logbook/readings");
        var response = handler.handleMaxUpload(new MaxUploadSizeExceededException(11 * 1024 * 1024), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody().code()).isEqualTo(LogbookErrorCode.EVIDENCE_FILE_TOO_LARGE);
    }

    @Test
    void sfM5304CatalogImportPathMapsToCatalogFileTooLarge() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getRequestURI()).thenReturn("/api/logbook/admin/catalog/import");
        var response = handler.handleMaxUpload(new MaxUploadSizeExceededException(11 * 1024 * 1024), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody().code()).isEqualTo(LogbookErrorCode.CATALOG_FILE_TOO_LARGE);
    }
}