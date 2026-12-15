package com.factory.central.trend;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M45")
class TrendIntervalParserTest {

    @Test
    void parsesWhitelistTokens() {
        assertThat(TrendIntervalParser.parseRequired("1H").token()).isEqualTo("1h");
        assertThat(TrendIntervalParser.parseRequired("5m").postgresInterval()).isEqualTo("5 minutes");
    }

    @Test
    void rejectsUnknownInterval() {
        assertThatThrownBy(() -> TrendIntervalParser.parseRequired("30s"))
                .isInstanceOf(TrendIntervalException.class);
    }

    @Test
    void enforcesBucketCap() {
        TrendInterval interval = TrendIntervalParser.parseRequired("1m");
        Instant from = Instant.parse("2026-01-01T00:00:00Z");
        Instant to = from.plusSeconds(60L * 1001);
        assertThatThrownBy(() -> interval.assertBucketCap(from, to))
                .isInstanceOf(TrendIntervalException.class)
                .hasMessageContaining("1000 buckets");
    }
}