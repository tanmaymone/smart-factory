package com.factory.central.ingestion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.factory.central.cache.AlarmSeverity;
import com.factory.central.cache.InMemoryLatestTagCache;
import com.factory.central.cache.LatestTagState;
import com.factory.central.registry.Protocol;
import com.factory.central.registry.RegistryLifecycle;
import com.factory.central.registry.RegistryLivenessService;
import com.factory.central.registry.TagDataType;
import com.factory.central.registry.TagMapping;
import com.factory.central.registry.TagMappingRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@Tag("SF-M4")
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LatestTagCacheHydrationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-20T15:00:00Z");

    @Mock
    private TelemetryHistoryRepository historyRepository;

    @Mock
    private TagMappingRepository tagMappingRepository;

    @Mock
    private RegistryLivenessService livenessService;

    private InMemoryLatestTagCache cache;
    private LatestTagCacheHydrationService service;

    @BeforeEach
    void setUp() {
        cache = new InMemoryLatestTagCache();
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new LatestTagCacheHydrationService(
                cache, historyRepository, tagMappingRepository, livenessService, clock);
    }

    @Test
    void hydratesLatestHistoryEvenWhenOlderThanTagStaleWindow() {
        TagMapping tag = activeTag("HOWRAH", "MX", "TEMPERATURE");
        when(tagMappingRepository.findBySiteIdAndLineId("HOWRAH", "MX")).thenReturn(List.of(tag));
        when(livenessService.isLive(tag)).thenReturn(true);
        Instant agedSample = NOW.minus(Duration.ofMinutes(15));
        when(historyRepository.findLatestPerTag("HOWRAH", "MX"))
                .thenReturn(List.of(new TelemetryHistoryRow(
                        agedSample,
                        "HOWRAH",
                        "MX",
                        "TEMPERATURE",
                        181.0,
                        null,
                        null,
                        "GOOD")));
        when(tagMappingRepository.findBySiteIdAndLineIdAndTagCode("HOWRAH", "MX", "TEMPERATURE"))
                .thenReturn(Optional.of(tag));

        int hydrated = service.hydrateMissing("HOWRAH", "MX", null);

        assertThat(hydrated).isEqualTo(1);
        Optional<LatestTagState> state = cache.get("HOWRAH", "MX", "TEMPERATURE");
        assertThat(state).isPresent();
        assertThat(state.get().value()).isEqualTo(181.0);
        assertThat(state.get().timestamp()).isEqualTo(agedSample);
        assertThat(state.get().severity()).isEqualTo(AlarmSeverity.NONE);
    }

    private static TagMapping activeTag(String siteId, String lineId, String tagCode) {
        return new TagMapping(
                UUID.randomUUID(),
                siteId,
                lineId,
                tagCode,
                "Temperature",
                Protocol.OPC_UA,
                "opc.tcp://localhost:53530/OPCUA/SimulationServer",
                "nsu=http://www.prosysopc.com/OPCUA/SimulationNodes/;i=1008",
                TagDataType.FLOAT,
                "C",
                false,
                null,
                null,
                0,
                null,
                null,
                null,
                null,
                null,
                RegistryLifecycle.ACTIVE);
    }
}