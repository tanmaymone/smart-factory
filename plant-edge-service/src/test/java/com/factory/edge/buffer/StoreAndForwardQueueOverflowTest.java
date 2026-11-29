package com.factory.edge.buffer;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("EDGE-M45-02")
class StoreAndForwardQueueOverflowTest {

    private static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");

    @TempDir
    Path tempDir;

    @Test
    void overflowPersistsDropCountAcrossRestart() {
        Path db = tempDir.resolve("overflow.db");
        ControllableLink link = new ControllableLink();
        link.available = false;
        Clock clock = Clock.fixed(T0, ZoneOffset.UTC);

        try (StoreAndForwardQueue queue =
                new StoreAndForwardQueue(link, db, 5, 32, 10L, new ObjectMapper(), clock)) {
            for (int i = 0; i < 8; i++) {
                queue.offer(record("TAG_" + i));
            }
            BufferStats stats = queue.stats();
            assertThat(stats.bufferedCount()).isEqualTo(5);
            assertThat(stats.maxCapacity()).isEqualTo(5);
            assertThat(stats.utilizationPercent()).isEqualTo(100.0);
            assertThat(stats.droppedCount()).isEqualTo(3);
            assertThat(stats.lastDroppedAt()).isEqualTo(T0);
        }

        try (StoreAndForwardQueue reopened =
                new StoreAndForwardQueue(link, db, 5, 32, 10L, new ObjectMapper(), clock)) {
            BufferStats stats = reopened.stats();
            assertThat(stats.bufferedCount()).isEqualTo(5);
            assertThat(stats.droppedCount()).isEqualTo(3);
            assertThat(stats.lastDroppedAt()).isEqualTo(T0);
        }
    }

    private static TelemetryRecord record(String tagCode) {
        return new TelemetryRecord(
                "INDORE",
                "LINE-01",
                tagCode,
                "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1001",
                1.0,
                TelemetryRecord.TYPE_DOUBLE,
                "GOOD",
                null,
                T0,
                T0,
                null);
    }

    private static final class ControllableLink implements TelemetryLink {
        boolean available;
        final CopyOnWriteArrayList<TelemetryRecord> published = new CopyOnWriteArrayList<>();

        @Override
        public void publish(TelemetryRecord record) throws LinkUnavailableException {
            if (!available) {
                throw new LinkUnavailableException("down");
            }
            published.add(record);
        }

        @Override
        public boolean isAvailable() {
            return available;
        }

        @Override
        public void bindRecovery(Runnable onRecovered) {}
    }
}