package com.factory.central.recipe;

import com.factory.central.recipe.rule.RuleEvalTask;
import com.factory.central.recipe.service.RecipeProposalExpirySweeper;
import com.factory.central.recipe.signal.LineKey;
import com.factory.central.recipe.signal.TagSignalSnapshot;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
@Tag("SF-M63")
class RuleDwellAndCooldownTest extends RecipeM61TestSupport {

    @Container static final PostgreSQLContainer<?> postgres = POSTGRES;
    @Container static final GenericContainer<?> mosquitto = MOSQUITTO;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registerBaseProperties(registry);
    }

    @Autowired private RecipeProposalExpirySweeper proposalExpirySweeper;

    @Test
    void ruleEvalTaskCarriesImmutableEpochSnapshot() {
        Instant ts = Instant.parse("2026-01-01T00:00:00Z");
        TagSignalSnapshot snap = new TagSignalSnapshot(
                "REACTOR_TEMP_C",
                "C",
                com.factory.central.recipe.signal.DerivativeMode.QUADRATIC,
                com.factory.central.recipe.signal.SignalStatus.VALID,
                62.0,
                1.2,
                0.01,
                0.95,
                8,
                5,
                60,
                true,
                ts,
                ts,
                null,
                null,
                0L);
        RuleEvalTask task = new RuleEvalTask(
                new LineKey("INDORE", "LINE-01"),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                "BATCH-1",
                "INDORE",
                "LINE-01",
                "REACTOR_TEMP_C",
                62.0,
                "GOOD",
                ts,
                Map.of("REACTOR_TEMP_C", snap),
                3L,
                Map.of("REACTOR_TEMP_C", 1L));
        assertThat(task.lineDwellResetEpoch()).isEqualTo(3L);
        assertThat(task.tagDwellResetEpochs()).containsEntry("REACTOR_TEMP_C", 1L);
        assertThat(task.tagSnapshots().get("REACTOR_TEMP_C").filteredValue()).isEqualTo(62.0);
    }

    @Test
    void proposalSweeperIsIdempotentWhenNoPendingRows() {
        assertThat(proposalExpirySweeper.sweepExpired(Instant.now())).isZero();
    }
}