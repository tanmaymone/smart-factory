package com.factory.central.hmi.ast;

import static org.assertj.core.api.Assertions.assertThatCode;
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
                null,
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
                null,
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
                null,
                "T",
                null,
                true);
        assertThatThrownBy(() -> validator.validateDraft(800, 600, List.of(missingFraction)))
                .isInstanceOf(HmiException.class);
    }

    @Test
    void rejectsLegacySymbolKey() {
        HmiAstValidator validator = new HmiAstValidator(new HmiProperties());
        SymbolElement valve = sampleSymbol("VALVE");
        assertThatThrownBy(() -> validator.validateDraft(800, 600, List.of(valve)))
                .isInstanceOf(HmiException.class);
    }

    @Test
    void acceptsShapeSymbolKey() {
        HmiAstValidator validator = new HmiAstValidator(new HmiProperties());
        SymbolElement triangle = sampleSymbol("TRIANGLE");
        assertThatCode(() -> validator.validateDraft(800, 600, List.of(triangle)))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsInvalidPipeArrows() {
        HmiAstValidator validator = new HmiAstValidator(new HmiProperties());
        PipeElement bad = samplePipe("DOUBLE");
        assertThatThrownBy(() -> validator.validateDraft(800, 600, List.of(bad)))
                .isInstanceOf(HmiException.class);
    }

    @Test
    void acceptsPipeWithOmittedArrows() {
        HmiAstValidator validator = new HmiAstValidator(new HmiProperties());
        PipeElement pipe = samplePipe(null);
        assertThatCode(() -> validator.validateDraft(800, 600, List.of(pipe)))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsInvalidShapeStrokeWidth() {
        HmiAstValidator validator = new HmiAstValidator(new HmiProperties());
        SymbolElement fatStroke =
                sampleSymbol("TRIANGLE", 40, 0, null);
        assertThatThrownBy(() -> validator.validateDraft(800, 600, List.of(fatStroke)))
                .isInstanceOf(HmiException.class);
    }

    private static SymbolElement sampleSymbol(String symbolKey) {
        return sampleSymbol(symbolKey, null, null, null);
    }

    private static SymbolElement sampleSymbol(
            String symbolKey, Integer strokeWidth, Integer rotationDeg, java.util.List<HmiNormPoint> triangleVerts) {
        return new SymbolElement(
                "SYMBOL",
                "sym1",
                0,
                0,
                64,
                64,
                1,
                new ClickNone(),
                List.of(),
                null,
                symbolKey,
                null,
                strokeWidth,
                rotationDeg,
                triangleVerts);
    }

    private static PipeElement samplePipe(String arrows) {
        return new PipeElement(
                "PIPE",
                "pipe1",
                0,
                0,
                160,
                16,
                1,
                new ClickNone(),
                List.of(),
                null,
                "HORIZONTAL",
                arrows,
                null,
                null,
                null);
    }
}