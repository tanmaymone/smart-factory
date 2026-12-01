package com.factory.central.logbook.service;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class LogbookEvidenceImageProcessor {

    private static final int MAGIC_SNIFF_LEN = 12;
    private static final byte[] PNG_MAGIC = new byte[] {
        (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private final LogbookProperties.Evidence evidence;

    public LogbookEvidenceImageProcessor(LogbookProperties logbookProperties) {
        this.evidence = logbookProperties.getEvidence();
    }

    public enum EvidenceFormat {
        JPEG,
        PNG,
        WEBP
    }

    public static EvidenceFormat sniffMagicBytes(byte[] header) {
        if (header == null || header.length < 3) {
            return null;
        }
        if (header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF) {
            return EvidenceFormat.JPEG;
        }
        if (header.length >= 8 && matchesPrefix(header, PNG_MAGIC)) {
            return EvidenceFormat.PNG;
        }
        if (header.length >= MAGIC_SNIFF_LEN
                && header[0] == 'R'
                && header[1] == 'I'
                && header[2] == 'F'
                && header[3] == 'F'
                && header[8] == 'W'
                && header[9] == 'E'
                && header[10] == 'B'
                && header[11] == 'P') {
            return EvidenceFormat.WEBP;
        }
        return null;
    }

    public byte[] transcodeToJpeg(byte[] input) {
        EvidenceFormat format = sniffMagicBytes(input);
        if (format == null) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_UNSUPPORTED_MEDIA_TYPE,
                    "Evidence must be JPEG, PNG, or WebP",
                    HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        }
        int orientation = readExifOrientation(input);
        ImageReader reader = null;
        ImageInputStream iis = null;
        try {
            iis = ImageIO.createImageInputStream(new ByteArrayInputStream(input));
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                throw corrupt("No image reader available");
            }
            reader = readers.next();
            reader.setInput(iis, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            validateDimensions(width, height);
            int maxOut = evidence.getMaxOutputDimensionPx();
            int longEdge = Math.max(width, height);
            int sub = Math.max(1, longEdge / maxOut);
            var readParam = reader.getDefaultReadParam();
            if (sub > 1) {
                readParam.setSourceSubsampling(sub, sub, 0, 0);
            }
            BufferedImage decoded = reader.read(0, readParam);
            if (decoded == null) {
                throw corrupt("Image decode returned null");
            }
            BufferedImage oriented = applyOrientationAndDownscale(decoded, orientation, maxOut);
            return encodeJpeg(oriented);
        } catch (LogbookException ex) {
            throw ex;
        } catch (IOException ex) {
            throw corrupt(ex.getMessage());
        } finally {
            if (reader != null) {
                reader.dispose();
            }
            if (iis != null) {
                try {
                    iis.close();
                } catch (IOException ignored) {
                    // ignore
                }
            }
        }
    }

    public byte[] readBounded(InputStream in, long maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new LogbookException(
                        LogbookErrorCode.EVIDENCE_FILE_TOO_LARGE,
                        "Evidence file exceeds maximum upload size",
                        HttpStatus.PAYLOAD_TOO_LARGE);
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }

    private void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw corrupt("Invalid image dimensions");
        }
        int maxDim = evidence.getMaxInputDimensionPx();
        if (width > maxDim || height > maxDim) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_DIMENSIONS_EXCEEDED,
                    "Image dimensions exceed allowed limits",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
        long pixels = (long) width * (long) height;
        if (pixels > evidence.getMaxInputPixels()) {
            throw new LogbookException(
                    LogbookErrorCode.EVIDENCE_DIMENSIONS_EXCEEDED,
                    "Image pixel count exceeds allowed limits",
                    HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }

    private static int readExifOrientation(byte[] input) {
        try {
            Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(input));
            ExifIFD0Directory dir = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (dir != null && dir.containsTag(ExifIFD0Directory.TAG_ORIENTATION)) {
                Integer o = dir.getInteger(ExifIFD0Directory.TAG_ORIENTATION);
                if (o != null && o > 0) {
                    return o;
                }
            }
        } catch (Exception ignored) {
            // no EXIF
        }
        return 1;
    }

    private BufferedImage applyOrientationAndDownscale(BufferedImage source, int orientation, int maxOut) {
        int w = source.getWidth();
        int h = source.getHeight();
        boolean swap = orientation >= 5 && orientation <= 8;
        int cw = swap ? h : w;
        int ch = swap ? w : h;
        double scale = Math.min(1.0, (double) maxOut / Math.max(cw, ch));
        int outW = Math.max(1, (int) Math.round(cw * scale));
        int outH = Math.max(1, (int) Math.round(ch * scale));
        BufferedImage dest = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = dest.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, outW, outH);
            AffineTransform tx = new AffineTransform();
            tx.translate(outW / 2.0, outH / 2.0);
            tx.scale(scale, scale);
            applyExifTransform(tx, orientation, w, h);
            tx.translate(-w / 2.0, -h / 2.0);
            g.drawImage(source, tx, null);
        } finally {
            g.dispose();
        }
        return dest;
    }

    private static void applyExifTransform(AffineTransform tx, int orientation, int w, int h) {
        switch (orientation) {
            case 2 -> tx.scale(-1, 1);
            case 3 -> tx.rotate(Math.PI);
            case 4 -> {
                tx.scale(1, -1);
                tx.translate(0, -h);
            }
            case 5 -> {
                tx.rotate(Math.PI / 2);
                tx.scale(1, -1);
            }
            case 6 -> tx.rotate(Math.PI / 2);
            case 7 -> {
                tx.rotate(-Math.PI / 2);
                tx.scale(1, -1);
            }
            case 8 -> tx.rotate(-Math.PI / 2);
            default -> {
                // orientation 1 or unknown
            }
        }
    }

    private byte[] encodeJpeg(BufferedImage rgb) throws IOException {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw corrupt("JPEG encoder unavailable");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream jpegOut = new ByteArrayOutputStream();
        MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(jpegOut);
        try {
            writer.setOutput(ios);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(evidence.getJpegQuality());
            writer.write(null, new IIOImage(rgb, null, null), param);
        } finally {
            writer.dispose();
            ios.close();
        }
        return jpegOut.toByteArray();
    }

    private static boolean matchesPrefix(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static LogbookException corrupt(String message) {
        return new LogbookException(
                LogbookErrorCode.EVIDENCE_IMAGE_CORRUPT,
                message == null || message.isBlank() ? "Evidence image is corrupt or unreadable" : message,
                HttpStatus.BAD_REQUEST);
    }
}