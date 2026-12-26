package com.factory.central.report.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Tag("SF-RPT-BRAND")
class ReportExceptionHandlerUploadRoutingTest {

    private final ReportExceptionHandler handler = new ReportExceptionHandler();

    @Test
    void maxUploadMapsToReportLogoTooLarge() {
        var response = handler.handleMaxUpload(new MaxUploadSizeExceededException(12 * 1024 * 1024));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(response.getBody().code()).isEqualTo(ReportErrorCode.LOGO_TOO_LARGE);
    }
}