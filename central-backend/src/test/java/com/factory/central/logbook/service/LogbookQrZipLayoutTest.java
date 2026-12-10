package com.factory.central.logbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.service.LogbookQrService.QrTarget;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M54")
class LogbookQrZipLayoutTest {

    @Test
    void sfM5402EntriesSitUnderLineAndAreaFolders() {
        UUID id = UUID.fromString("018f0000-0000-7000-8000-000000000001");
        QrTarget boiler = target(id, "LINE-01", "Boiler House", "EQ-1");
        assertThat(LogbookQrService.zipEntryName(boiler))
                .isEqualTo("LINE-01/Boiler_House/EQ-1_018f0000.png");

        QrTarget unassigned = target(id, "LINE-01", null, "EQ-1");
        assertThat(LogbookQrService.zipEntryName(unassigned))
                .isEqualTo("LINE-01/no-area/EQ-1_018f0000.png");
    }

    @Test
    void sfM5403BatchZipLeavesCallerStreamOpen() throws Exception {
        LogbookProperties properties = new LogbookProperties();
        properties.getQr().setSizePx(128);
        LogbookQrService service = new LogbookQrService(null, null, null, properties);
        UUID id = UUID.fromString("018f0000-0000-7000-8000-0000000000ab");
        TrackingStream raw = new TrackingStream();

        service.writeBatchZip(List.of(target(id, "LINE-02", "Cooling", "P-1")), raw);

        assertThat(raw.closed).isFalse();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(raw.toByteArray()))) {
            assertThat(zip.getNextEntry().getName()).isEqualTo("LINE-02/Cooling/P-1_018f0000.png");
            assertThat(zip.readAllBytes().length).isGreaterThan(100);
            assertThat(zip.getNextEntry()).isNull();
        }
    }

    private static QrTarget target(UUID id, String lineId, String area, String businessId) {
        return new QrTarget(id, "INDORE", lineId, area, businessId, id, "https://sf.local/round/scan/" + id);
    }

    private static final class TrackingStream extends ByteArrayOutputStream {
        private boolean closed;

        @Override
        public void close() {
            closed = true;
        }
    }
}
