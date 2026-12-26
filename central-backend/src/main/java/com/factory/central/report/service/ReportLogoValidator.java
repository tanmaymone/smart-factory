package com.factory.central.report.service;

import com.factory.central.report.domain.ReportErrorCode;
import com.factory.central.report.domain.ReportException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

@Component
public class ReportLogoValidator {

    public record ValidatedLogo(String mediaType, String fileExt, byte[] bytes) {}

    public ValidatedLogo validate(byte[] bytes, String declaredContentType) {
        if (bytes == null || bytes.length == 0) {
            throw new ReportException(ReportErrorCode.LOGO_INVALID, "Logo file is empty", HttpStatus.BAD_REQUEST);
        }
        String mediaType = sniffMediaType(bytes);
        if (mediaType == null) {
            throw new ReportException(
                    ReportErrorCode.LOGO_UNSUPPORTED_MEDIA, "Unsupported logo media type", HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        if (declaredContentType != null
                && !declaredContentType.isBlank()
                && !declaredContentType.equalsIgnoreCase(mediaType)) {
            throw new ReportException(
                    ReportErrorCode.LOGO_UNSUPPORTED_MEDIA, "Content-Type mismatch", HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        String format = mediaType.equals(MediaType.IMAGE_PNG_VALUE) ? "png" : "jpeg";
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (in == null) {
                throw invalid();
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw invalid();
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                int w = reader.getWidth(0);
                int h = reader.getHeight(0);
                if (w < 1 || w > 4096 || h < 1 || h > 4096) {
                    throw new ReportException(
                            ReportErrorCode.LOGO_INVALID, "Logo dimensions out of range", HttpStatus.BAD_REQUEST);
                }
                reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw invalid();
        }
        return new ValidatedLogo(mediaType, format, bytes);
    }

    private static ReportException invalid() {
        return new ReportException(ReportErrorCode.LOGO_INVALID, "Logo file is invalid", HttpStatus.BAD_REQUEST);
    }

    private static String sniffMediaType(byte[] header) {
        if (header.length >= 8
                && header[0] == (byte) 0x89
                && header[1] == 'P'
                && header[2] == 'N'
                && header[3] == 'G') {
            return MediaType.IMAGE_PNG_VALUE;
        }
        if (header.length >= 3 && header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF) {
            return MediaType.IMAGE_JPEG_VALUE;
        }
        return null;
    }
}