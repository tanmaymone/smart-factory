package com.factory.central.logbook.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.logbook.domain.LogbookException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;

@Tag("SF-M53")
class LogbookReadingMultipartPartsTest {

    @Test
    void multipartResolverPathRejectsDuplicatePayloadParts() {
        MockMultipartHttpServletRequest request = new MockMultipartHttpServletRequest();
        request.setMethod("POST");
        request.addFile(new MockMultipartFile("payload", "", MediaType.APPLICATION_JSON_VALUE, "{\"x\":1}".getBytes()));
        request.addFile(new MockMultipartFile("payload", "", MediaType.APPLICATION_JSON_VALUE, "{\"y\":2}".getBytes()));
        assertThatThrownBy(() -> LogbookReadingMultipartParts.parse(request))
                .isInstanceOf(LogbookException.class);
    }

    @Test
    void multipartResolverPathRejectsDuplicateEvidencePartNames() {
        MockMultipartHttpServletRequest request = new MockMultipartHttpServletRequest();
        request.setMethod("POST");
        request.addFile(new MockMultipartFile("payload", "", MediaType.APPLICATION_JSON_VALUE, "{}".getBytes()));
        request.addFile(new MockMultipartFile("evidence:dup", "a.png", MediaType.IMAGE_PNG_VALUE, new byte[] {1}));
        request.addFile(new MockMultipartFile("evidence:dup", "b.png", MediaType.IMAGE_PNG_VALUE, new byte[] {2}));
        assertThatThrownBy(() -> LogbookReadingMultipartParts.parse(request))
                .isInstanceOf(LogbookException.class);
    }

    @Test
    void multipartResolverPathRejectsBareEvidencePart() {
        MockMultipartHttpServletRequest request = new MockMultipartHttpServletRequest();
        request.setMethod("POST");
        request.addFile(new MockMultipartFile("payload", "", MediaType.APPLICATION_JSON_VALUE, "{}".getBytes()));
        request.addFile(new MockMultipartFile("evidence", "bare.jpg", MediaType.IMAGE_JPEG_VALUE, new byte[] {1}));
        assertThatThrownBy(() -> LogbookReadingMultipartParts.parse(request))
                .isInstanceOf(LogbookException.class)
                .hasMessageContaining("Unmapped");
    }
}