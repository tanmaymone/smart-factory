package com.factory.central.logbook;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockPart;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

public final class LogbookEvidenceTestSupport {

    public static final String DEFAULT_REF = "photo1";

    private LogbookEvidenceTestSupport() {}

    public static byte[] smallPng() throws Exception {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 8; x++) {
            for (int y = 0; y < 8; y++) {
                image.setRGB(x, y, Color.CYAN.getRGB());
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    public static MockPart payloadPart(String json) {
        MockPart part = new MockPart("payload", json.getBytes(StandardCharsets.UTF_8));
        part.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return part;
    }

    public static MockPart evidencePart(String evidenceRef, byte[] body) {
        MockPart part = new MockPart("evidence:" + evidenceRef, "photo.png", body);
        part.getHeaders().setContentType(MediaType.IMAGE_PNG);
        return part;
    }

    public static MockMultipartHttpServletRequestBuilder readingsMultipart(MockPart payload, MockPart... evidence) {
        MockMultipartHttpServletRequestBuilder builder =
                MockMvcRequestBuilders.multipart("/api/logbook/readings").part(payload);
        for (MockPart file : evidence) {
            builder.part(file);
        }
        return builder;
    }
}