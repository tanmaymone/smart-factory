package com.factory.central.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.InMemoryLatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.cache.TelemetryStreamSink;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M45")
class LatestTagCacheMonotonicUpdateTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private TelemetryStreamSink streamSink;
    private InMemoryLatestTagCache cache;
    private TelemetryIngestService ingestService;

    @BeforeEach
    void setUp() {
        TagMappingRepository tagMappingRepository = mock(TagMappingRepository.class);
        cache = new InMemoryLatestTagCache();
        streamSink = mock(TelemetryStreamSink.class);
        TelemetryHistoryRepository historyRepository = mock(TelemetryHistoryRepository.class);
        TelemetryProperties properties = new TelemetryProperties();
        TelemetryBatchWriter batchWriter =
                new TelemetryBatchWriter(historyRepository, properties, new SimpleMeterRegistry());
        Clock clock = Clock.fixed(Instant.parse("2026-11-19T12:10:00Z"), ZoneOffset.UTC);
        RegistryLivenessService livenessService = mock(RegistryLivenessService.class);
        when(livenessService.isLive(any(TagMapping.class))).thenReturn(true);

        TagMapping tag = tempTag();
        when(tagMappingRepository.findBySiteIdAndLineIdAndTagCode("INDORE", "LINE-01", "REACTOR_TEMP_C"))
                .thenReturn(Optional.of(tag));

        ingestService = new TelemetryIngestService(
                tagMappingRepository,
                new AlarmEvaluator(),
                cache,
                livenessService,
                batchWriter,
                streamSink,
                clock);
    }

    @Test
    void olderReplaySampleDoesNotRegressLatestCacheOrSse() {
        Instant newer = Instant.parse("2026-11-19T12:05:00Z");
        cache.put(LatestTagState.initial(
                "INDORE",
                "LINE-01",
                "REACTOR_TEMP_C",
                72.0,
                "GOOD",
                newer,
                AlarmSeverity.NONE,
                null));

        ingest(70.0, "2026-11-19T12:00:00Z");

        LatestTagState latest = cache.get("INDORE", "LINE-01", "REACTOR_TEMP_C").orElseThrow();
        assertThat(latest.timestamp()).isEqualTo(newer);
        assertThat(latest.value()).isEqualTo(72.0);
        verify(streamSink, never()).publishTag(any());
    }

    @Test
    void isOlderSampleTreatsEqualTimestampAsFresh() {
        Instant t = Instant.parse("2026-11-19T12:00:00Z");
        assertThat(TelemetryIngestService.isOlderSample(t, t)).isFalse();
        assertThat(TelemetryIngestService.isOlderSample(t.minusSeconds(5), t)).isTrue();
        assertThat(TelemetryIngestService.isOlderSample(t, null)).isFalse();
    }

    private void ingest(double value, String sourceTimestamp) {
        ObjectNode body = objectMapper.createObjectNode();
        body.put("siteId", "INDORE");
        body.put("lineId", "LINE-01");
        body.put("tagCode", "REACTOR_TEMP_C");
        body.put("value", value);
        body.put("quality", "GOOD");
        body.put("sourceTimestamp", sourceTimestamp);
        IngestResult result = ingestService.ingestHttp(body);
        assertThat(result.accepted()).isEqualTo(1);
    }

    private static TagMapping tempTag() {
        return new TagMapping(
                UUID.randomUUID(),
                "INDORE",
                "LINE-01",
                "REACTOR_TEMP_C",
                "Reactor temperature",
                Protocol.OPC_UA,
                "opc.tcp://localhost",
                "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1002",
                TagDataType.FLOAT,
                "°C",
                false,
                null,
                null,
                0.2,
                30.0,
                70.0,
                20.0,
                80.0,
                null);
    }
}