package com.factory.central.hmi.ast;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.hmi.domain.HmiVersionStatus;
import com.factory.central.hmi.persistence.HmiScreenRow;
import com.factory.central.hmi.persistence.HmiVersionRow;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HmiCanonicalHashTest {

    @Test
    void stableSha256HexAcrossElementOrder() {
        UUID screenId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID versionId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Instant now = Instant.parse("2025-01-01T00:00:00Z");
        HmiScreenRow screen =
                new HmiScreenRow(screenId, "S", "L", "MAIN", "Main", true, "owner", now, now);
        HmiVersionRow version = new HmiVersionRow(
                versionId,
                screenId,
                1,
                HmiVersionStatus.DRAFT,
                1,
                800,
                600,
                null,
                null,
                "[]",
                List.of("T_B", "T_A"),
                null,
                "owner",
                "creator",
                now,
                null,
                null);
        StaticTextBoxElement a = new StaticTextBoxElement(
                "STATIC_TEXT_BOX", "b", 0, 0, 10, 10, 0, new ClickNone(), List.of(), null, "B", null);
        StaticTextBoxElement b = new StaticTextBoxElement(
                "STATIC_TEXT_BOX", "a", 0, 0, 10, 10, 0, new ClickNone(), List.of(), null, "A", null);
        HmiCanonicalHash hash = new HmiCanonicalHash();
        String h1 = hash.compute(screen, version, List.of(a, b));
        String h2 = hash.compute(screen, version, List.of(b, a));
        assertThat(h1).isEqualTo(h2).hasSize(64);
    }
}