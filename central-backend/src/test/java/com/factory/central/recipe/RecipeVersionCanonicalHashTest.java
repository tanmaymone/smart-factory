package com.factory.central.recipe;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.recipe.domain.CqaSpec;
import com.factory.central.recipe.domain.FailureModeSpec;
import com.factory.central.recipe.domain.Recipe;
import com.factory.central.recipe.domain.RecipePhase;
import com.factory.central.recipe.domain.RecipeVersion;
import com.factory.central.recipe.domain.RecipeVersionStatus;
import com.factory.central.recipe.domain.TargetSetpoint;
import com.factory.central.recipe.service.RecipeVersionCanonicalHash;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M61")
class RecipeVersionCanonicalHashTest {

    private final RecipeVersionCanonicalHash hash = new RecipeVersionCanonicalHash(new ObjectMapper());

    @Test
    void producesDeterministic64HexSha256() {
        UUID recipeId = UUID.fromString("11111111-1111-4111-8111-111111111111");
        Recipe recipe =
                new Recipe(recipeId, "INDORE", "LINE-01", "RCP-01", "Batch Recipe", null, "admin", Instant.EPOCH);
        UUID versionId = UUID.fromString("22222222-2222-4222-8222-222222222222");
        RecipeVersion version = new RecipeVersion(
                versionId,
                recipeId,
                1,
                RecipeVersionStatus.DRAFT,
                "API",
                List.of(new CqaSpec("pH", null, 6.5, 7.5, null)),
                List.of(new FailureModeSpec("FM1", "Overheat", null, null)),
                null,
                "creator",
                Instant.EPOCH,
                null,
                null);
        List<RecipePhase> phases = List.of(new RecipePhase(
                UUID.randomUUID(),
                versionId,
                1,
                "HEAT",
                "Heat",
                null,
                null,
                null,
                60,
                120,
                List.of(new TargetSetpoint("REACTOR_TEMP_C", 40.0, 1.0, "C")),
                List.of("REACTOR_TEMP_SP")));
        String first = hash.compute(recipe, version, phases);
        String second = hash.compute(recipe, version, phases);
        assertThat(first).isEqualTo(second);
        assertThat(first).hasSize(64).matches("[0-9a-f]+");
    }
}