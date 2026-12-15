package com.factory.edge.opcua;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("EDGE-RECONNECT")
class SubscriptionStallTest {

    private static final Instant T0 = Instant.parse("2026-12-15T09:50:04Z");

    @Test
    void steadyValueDuringSilenceIsNotAStall() {
        Instant now = T0.plusMillis(SubscriptionStall.SILENCE_MS + 1);
        assertThat(SubscriptionStall.silent(T0, now)).isTrue();
        assertThat(SubscriptionStall.missedUpdate(111.1777d, 111.1777f)).isFalse();
    }

    @Test
    void changedValueAfterSilenceIsAStall() {
        Instant now = T0.plusSeconds(20);
        assertThat(SubscriptionStall.silent(T0, now)).isTrue();
        assertThat(SubscriptionStall.missedUpdate(111.1777d, 130.3d)).isTrue();
    }

    @Test
    void freshNotificationSkipsTheRead() {
        Instant now = T0.plusSeconds(2);
        assertThat(SubscriptionStall.silent(T0, now)).isFalse();
    }

    @Test
    void missingLastSampleWithAServerValueIsAStall() {
        assertThat(SubscriptionStall.silent(null, T0)).isTrue();
        assertThat(SubscriptionStall.missedUpdate(null, 42)).isTrue();
        assertThat(SubscriptionStall.missedUpdate(null, null)).isFalse();
    }
}
