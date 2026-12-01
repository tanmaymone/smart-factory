package com.factory.central.logbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.factory.central.logbook.LogbookIdGenerator;
import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import com.factory.central.logbook.storage.LogbookObjectStorage;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

@Tag("SF-M53")
class LogbookEvidenceServiceTest {

    private ExecutorService executor;
    private LogbookEvidenceService service;
    private LogbookEvidenceImageProcessor processor;
    private LogbookObjectStorage storage;
    private CountDownLatch releaseLatch;
    private CountDownLatch holdLatch;

    @BeforeEach
    void setUp() throws Exception {
        executor = Executors.newFixedThreadPool(3);
        LogbookProperties props = new LogbookProperties();
        props.getEvidence().setMaxConcurrentTranscodes(2);
        props.getEvidence().setTranscodeAcquireTimeoutMs(150);
        props.getEvidence().setMaxUploadBytes(10 * 1024 * 1024);
        processor = mock(LogbookEvidenceImageProcessor.class);
        storage = mock(LogbookObjectStorage.class);
        LogbookIdGenerator ids = mock(LogbookIdGenerator.class);
        when(ids.newId()).thenReturn(UUID.fromString("018f0000-0000-7000-8000-000000000001"));
        service = new LogbookEvidenceService(props, processor, storage, ids);
        service.initSemaphore();
        releaseLatch = new CountDownLatch(1);
        holdLatch = new CountDownLatch(2);
        when(processor.readBounded(any(), anyLong()))
                .thenAnswer(inv -> inv.getArgument(0, java.io.InputStream.class).readAllBytes());
        when(processor.transcodeToJpeg(any())).thenAnswer(inv -> {
            holdLatch.countDown();
            releaseLatch.await(5, TimeUnit.SECONDS);
            return minimalJpeg();
        });
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    void sfM5304RejectsWhenTranscodePermitsExhausted() throws Exception {
        byte[] png = smallPng();
        MockMultipartFile file = new MockMultipartFile("evidence", "photo.png", "image/png", png);
        AtomicInteger success = new AtomicInteger();
        Future<?> f1 = executor.submit(() -> {
            service.processAndStore("INDORE", "LINE-01", UUID.randomUUID(), file);
            success.incrementAndGet();
        });
        Future<?> f2 = executor.submit(() -> {
            service.processAndStore("INDORE", "LINE-01", UUID.randomUUID(), file);
            success.incrementAndGet();
        });
        holdLatch.await(5, TimeUnit.SECONDS);
        assertThatThrownBy(() -> service.processAndStore("INDORE", "LINE-01", UUID.randomUUID(), file))
                .isInstanceOf(LogbookException.class)
                .satisfies(ex -> assertThat(((LogbookException) ex).getCode())
                        .isEqualTo(LogbookErrorCode.EVIDENCE_PROCESSOR_BUSY));
        releaseLatch.countDown();
        f1.get(5, TimeUnit.SECONDS);
        f2.get(5, TimeUnit.SECONDS);
        assertThat(success.get()).isEqualTo(2);
        String key =
                service.processAndStore("INDORE", "LINE-01", UUID.randomUUID(), file);
        assertThat(key).startsWith("logbook/evidence/");
    }

    private static byte[] smallPng() throws Exception {
        BufferedImage img = new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, Color.GREEN.getRGB());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static byte[] minimalJpeg() {
        return new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xD9};
    }
}