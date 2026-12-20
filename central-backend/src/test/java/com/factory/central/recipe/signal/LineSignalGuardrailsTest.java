package com.factory.central.recipe.signal;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.ingestion.TelemetrySampleEvent;
import com.factory.central.recipe.RecipeProperties;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M6R")
class LineSignalGuardrailsTest {

    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    private RecipeProperties.Signal props;
    private TagSignalWindow window;

    @BeforeEach
    void setUp() {
        RecipeProperties recipeProperties = new RecipeProperties();
        props = recipeProperties.getSignal();
        props.setWindowSec(60);
        props.setMaxGapMs(15_000L);
        props.setMaxLiveSkewMs(30_000L);
        props.setMaxFutureSkewMs(5_000L);
        props.setMinSamplesQuadratic(5);
        props.setMinSamplesLinear(3);
        window = new TagSignalWindow("REACTOR_TEMP_C", "C", DerivativeMode.QUADRATIC, props);
    }

    @Test
    void badQualityResetsWindow() {
        warmToValid(5);
        ingest(50.0, "BAD", T0.plusSeconds(10), T0.plusSeconds(10), online());
        TagSignalSnapshot snap = window.snapshot();
        assertThat(snap.status()).isEqualTo(SignalStatus.RESET);
        assertThat(snap.resetReason()).isEqualTo("QUALITY_BAD");
        assertThat(snap.valid()).isFalse();
    }

    @Test
    void maxGapResetsToSingleSample() {
        warmToValid(5);
        ingest(51.0, "GOOD", T0.plusSeconds(30), T0.plusSeconds(30), online());
        TagSignalSnapshot snap = window.snapshot();
        assertThat(snap.status()).isEqualTo(SignalStatus.RESET);
        assertThat(snap.resetReason()).isEqualTo("MAX_GAP_EXCEEDED");
        assertThat(snap.sampleCount()).isEqualTo(1);
    }

    @Test
    void staleTagResetsWindow() {
        warmToValid(5);
        ingest(50.0, "GOOD", T0.plusSeconds(10), T0.plusSeconds(10), new TagSignalWindow.IngestGuardrails(true, null, true, "TAG_EXPIRED"));
        assertThat(window.snapshot().status()).isEqualTo(SignalStatus.STALE);
        assertThat(window.snapshot().valid()).isFalse();
    }

    @Test
    void replaySkewIsIgnored() {
        warmToValid(5);
        TagSignalWindow.IngestOutcome outcome =
                window.ingest(sample(50.0, "GOOD", T0.minusSeconds(60), T0), online());
        assertThat(outcome.liveReplayIgnored()).isTrue();
        assertThat(window.snapshot().status()).isEqualTo(SignalStatus.VALID);
    }

    @Test
    void edgeOfflineResetsWindow() {
        warmToValid(5);
        ingest(50.0, "GOOD", T0.plusSeconds(10), T0.plusSeconds(10), new TagSignalWindow.IngestGuardrails(false, "EDGE_OFFLINE", false, null));
        assertThat(window.snapshot().status()).isEqualTo(SignalStatus.STALE);
        assertThat(window.snapshot().resetReason()).isEqualTo("EDGE_OFFLINE");
    }

    @Test
    void futureSkewIsDropped() {
        warmToValid(5);
        TagSignalWindow.IngestOutcome outcome =
                window.ingest(sample(50.0, "GOOD", T0.plusSeconds(20), T0.plusSeconds(10)), online());
        assertThat(outcome.liveReplayIgnored()).isTrue();
        assertThat(window.snapshot().filteredValue()).isEqualTo(22.0);
    }

    private void warmToValid(int n) {
        for (int i = 0; i < n; i++) {
            Instant ts = T0.plusSeconds(i);
            ingest(20.0 + i * 0.5, "GOOD", ts, ts, online());
        }
        assertThat(window.snapshot().status()).isEqualTo(SignalStatus.VALID);
    }

    private void ingest(double value, String quality, Instant source, Instant ingested, TagSignalWindow.IngestGuardrails g) {
        window.ingest(sample(value, quality, source, ingested), g);
    }

    private static TagSignalWindow.IngestGuardrails online() {
        return new TagSignalWindow.IngestGuardrails(true, null, false, null);
    }

    private static TelemetrySampleEvent sample(double value, String quality, Instant source, Instant ingested) {
        return new TelemetrySampleEvent("INDORE", "LINE-01", "REACTOR_TEMP_C", value, quality, source, ingested);
    }
}
