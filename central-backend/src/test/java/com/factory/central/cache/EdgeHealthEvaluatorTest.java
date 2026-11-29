package com.factory.central.cache;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.cache.TagFreshness.StaleReason;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M44")
class EdgeHealthEvaluatorTest {

  private static final Instant T0 = Instant.parse("2026-11-29T07:00:00Z");
  private final StalenessProperties props = props();

  @Test
  @Tag("SF-M44-01")
  void missedHeartbeatsMarkOfflineAndTagStale() {
    EdgeHealthState hb =
            new EdgeHealthState(
                    "INDORE",
                    T0,
                    T0,
                    true,
                    "UP",
                    1L,
                    "OPC_UA",
                    "opc.tcp://localhost:53530",
                    0);
    EdgeHealthView online = EdgeHealthEvaluator.evaluateSite(hb, T0, props);
    assertThat(online.status()).isEqualTo(EdgeHealthStatus.ONLINE);
    assertThat(online.stale()).isFalse();

    Instant t40 = T0.plusSeconds(40);
    EdgeHealthView offline = EdgeHealthEvaluator.evaluateSite(hb, t40, props);
    assertThat(offline.status()).isEqualTo(EdgeHealthStatus.OFFLINE);

    LatestTagState tag = sampleAt(T0);
    TagFreshness live = EdgeHealthEvaluator.evaluateTag(tag, online, T0, props);
    assertThat(live.stale()).isFalse();

    TagFreshness stale = EdgeHealthEvaluator.evaluateTag(tag, offline, t40, props);
    assertThat(stale.stale()).isTrue();
    assertThat(stale.staleReason()).isEqualTo(StaleReason.EDGE_OFFLINE);
  }

  @Test
  void unknownHeartbeatFallsBackToTagAge() {
    LatestTagState tag = sampleAt(T0);
    EdgeHealthView unknown = EdgeHealthEvaluator.unknownView("INDORE", T0);
    TagFreshness fresh = EdgeHealthEvaluator.evaluateTag(tag, unknown, T0.plusSeconds(10), props);
    assertThat(fresh.stale()).isFalse();

    TagFreshness expired = EdgeHealthEvaluator.evaluateTag(tag, unknown, T0.plusSeconds(70), props);
    assertThat(expired.stale()).isTrue();
    assertThat(expired.staleReason()).isEqualTo(StaleReason.TAG_EXPIRED);
  }

  @Test
  @Tag("SF-M44-02")
  void idleEdgeNeverMarksTagsStale() {
    EdgeHealthState idle =
            new EdgeHealthState("INDORE", T0, T0, false, "IDLE", 2L, "OPC_UA", "opc.tcp://localhost", 0);
    EdgeHealthView view = EdgeHealthEvaluator.evaluateSite(idle, T0, props);
    assertThat(view.status()).isEqualTo(EdgeHealthStatus.IDLE);
    assertThat(view.stale()).isFalse();

    LatestTagState tag = sampleAt(T0);
    TagFreshness freshness =
            EdgeHealthEvaluator.evaluateTag(tag, view, T0.plusSeconds(120), props);
    assertThat(freshness.ageMs()).isEqualTo(120_000L);
    assertThat(freshness.stale()).isFalse();
  }

  private static LatestTagState sampleAt(Instant ts) {
    return new LatestTagState(
            "INDORE",
            "LINE-01",
            "REACTOR_TEMP_C",
            42.0,
            "GOOD",
            ts,
            AlarmSeverity.NONE,
            AlarmDirection.LOW,
            false,
            null,
            null,
            "FLOAT",
            true);
  }

  private static StalenessProperties props() {
    StalenessProperties p = new StalenessProperties();
    p.setEdgeHeartbeatStaleMs(30_000);
    p.setTagStaleMs(60_000);
    return p;
  }
}