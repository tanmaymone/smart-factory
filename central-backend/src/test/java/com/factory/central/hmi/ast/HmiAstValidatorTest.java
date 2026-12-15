package com.factory.central.hmi.ast;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.hmi.HmiProperties;
import com.factory.central.hmi.domain.HmiException;
import java.util.List;
import org.junit.jupiter.api.Test;

class HmiAstValidatorTest {

    @Test
    void rejectsBetweenWithoutValueTo() {
        HmiProperties props = new HmiProperties();
        HmiAstValidator validator = new HmiAstValidator(props);
        IoFieldElement el = new IoFieldElement(
                "IO_FIELD",
                "a",
                0,
                0,
                80,
                30,
                0,
                new ClickNone(),
                List.of(new HmiAnimRule(
                        HmiCompareOp.BETWEEN,
                        "T",
                        1.0,
                        null,
                        new HmiAnimEffect(HmiEffectKind.VISIBLE, null, true))),
                "T",
                0,
                false);
        assertThatThrownBy(() -> validator.validateDraft(800, 600, List.of(el)))
                .isInstanceOf(HmiException.class);
    }

    @Test
    void rejectsNullGeometryAndFractionDigits() {
        HmiProperties props = new HmiProperties();
        HmiAstValidator validator = new HmiAstValidator(props);
        IoFieldElement missingX = new IoFieldElement(
                "IO_FIELD",
                "a",
                null,
                0,
                80,
                30,
                0,
                new ClickNone(),
                List.of(),
                "T",
                1,
                true);
        assertThatThrownBy(() -> validator.validateDraft(800, 600, List.of(missingX)))
                .isInstanceOf(HmiException.class);

        IoFieldElement missingFraction = new IoFieldElement(
                "IO_FIELD",
                "b",
                0,
                0,
                80,
                30,
                0,
                new ClickNone(),
                List.of(),
                "T",
                null,
                true);
        assertThatThrownBy(() -> validator.validateDraft(800, 600, List.of(missingFraction)))
                .isInstanceOf(HmiException.class);
    }
}