package com.factory.central.logbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;
import com.drew.metadata.exif.GpsDirectory;
import com.drew.imaging.ImageMetadataReader;
import com.factory.central.logbook.domain.LogbookException;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M53")
class LogbookEvidenceImageProcessorTest {

    private LogbookEvidenceImageProcessor processor;

    @BeforeEach
    void setUp() {
        LogbookProperties props = new LogbookProperties();
        processor = new LogbookEvidenceImageProcessor(props);
    }

    @Test
    void sfM5303RejectsSpoofedMagicBytes() {
        assertThat(LogbookEvidenceImageProcessor.sniffMagicBytes("hello".getBytes())).isNull();
        assertThat(LogbookEvidenceImageProcessor.sniffMagicBytes("<svg/>".getBytes())).isNull();
    }

    @Test
    void sfM5304RejectsPixelBombPngHeader() throws Exception {
        byte[] bomb = pngWithDeclaredDimensions(5000, 5000);
        assertThatThrownBy(() -> processor.transcodeToJpeg(bomb))
                .isInstanceOf(LogbookException.class)
                .satisfies(ex -> assertThat(((LogbookException) ex).getCode())
                        .isEqualTo(LogbookErrorCode.EVIDENCE_DIMENSIONS_EXCEEDED));
    }

    @Test
    void sfM5302TranscodesSmallWebpToJpeg() throws Exception {
        BufferedImage img = new BufferedImage(12, 10, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.BLUE.getRGB());
        ByteArrayOutputStream webp = new ByteArrayOutputStream();
        if (!ImageIO.write(img, "webp", webp)) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "WebP writer unavailable");
        }
        byte[] jpeg = processor.transcodeToJpeg(webp.toByteArray());
        assertThat(jpeg[0]).isEqualTo((byte) 0xFF);
        assertThat(jpeg[1]).isEqualTo((byte) 0xD8);
    }

    @Test
    void sfM5302AppliesExifOrientationAndStripsMetadata() throws Exception {
        byte[] source;
        try (InputStream in =
                LogbookEvidenceImageProcessorTest.class.getResourceAsStream("/logbook/exif-orientation-6-80x40.jpg")) {
            assertThat(in).isNotNull();
            source = in.readAllBytes();
        }
        Metadata sourceMetadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(source));
        ExifIFD0Directory sourceExif = sourceMetadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
        assertThat(sourceExif).isNotNull();
        assertThat(sourceExif.getInteger(ExifIFD0Directory.TAG_ORIENTATION)).isEqualTo(6);
        byte[] stored = processor.transcodeToJpeg(source);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(stored));
        assertThat(decoded.getWidth()).isEqualTo(40);
        assertThat(decoded.getHeight()).isEqualTo(80);
        Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(stored));
        assertThat(metadata.getDirectoriesOfType(ExifIFD0Directory.class)).isEmpty();
        assertThat(metadata.getDirectoriesOfType(ExifSubIFDDirectory.class)).isEmpty();
        assertThat(metadata.getDirectoriesOfType(GpsDirectory.class)).isEmpty();
    }

    @Test
    void sfM5302TranscodesSmallPngToJpeg() throws Exception {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.RED.getRGB());
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(img, "png", png);
        byte[] jpeg = processor.transcodeToJpeg(png.toByteArray());
        assertThat(jpeg[0]).isEqualTo((byte) 0xFF);
        assertThat(jpeg[1]).isEqualTo((byte) 0xD8);
    }

    private static byte[] pngWithDeclaredDimensions(int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        byte[] png = out.toByteArray();
        putIntBE(png, 16, width);
        putIntBE(png, 20, height);
        CRC32 crc = new CRC32();
        crc.update(png, 12, 4);
        crc.update(png, 16, 13);
        long crcVal = crc.getValue();
        putIntBE(png, 29, (int) crcVal);
        return png;
    }

    private static void putIntBE(byte[] buf, int offset, int value) {
        buf[offset] = (byte) (value >> 24);
        buf[offset + 1] = (byte) (value >> 16);
        buf[offset + 2] = (byte) (value >> 8);
        buf[offset + 3] = (byte) value;
    }
}