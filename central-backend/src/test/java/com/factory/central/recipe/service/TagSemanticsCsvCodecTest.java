package com.factory.central.recipe.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.recipe.domain.RecipeErrorCode;
import com.factory.central.recipe.domain.RecipeException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M61")
class TagSemanticsCsvCodecTest {

    private final TagSemanticsCsvCodec codec = new TagSemanticsCsvCodec(new ObjectMapper());

    @Test
    void neutralizeFormulaPrefixesDangerousLeadingCharacters() {
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("=SUM(A1)")).isEqualTo("'=SUM(A1)");
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("+cmd")).isEqualTo("'+cmd");
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("-evil")).isEqualTo("'-evil");
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("@payload")).isEqualTo("'@payload");
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("\tpayload")).isEqualTo("'\tpayload");
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("\rpayload")).isEqualTo("'\rpayload");
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("plain note")).isEqualTo("plain note");
        assertThat(TagSemanticsCsvCodec.neutralizeFormula(null)).isNull();
        assertThat(TagSemanticsCsvCodec.neutralizeFormula("")).isEmpty();
    }

    @Test
    void exportCsvAppliesBomAndFormulaNeutralization() throws Exception {
        byte[] bytes =
                codec.exportCsv(List.of(new TagSemanticsCsvCodec.ExportRow(
                        "TEMP_C",
                        "",
                        "",
                        "",
                        "PV",
                        "[]",
                        "=OPEN VALVE")));
        assertThat(bytes[0]).isEqualTo((byte) 0xEF);
        assertThat(bytes[1]).isEqualTo((byte) 0xBB);
        assertThat(bytes[2]).isEqualTo((byte) 0xBF);
        String csv = new String(bytes, StandardCharsets.UTF_8);
        assertThat(csv).contains("'=OPEN VALVE");
    }

    @Test
    void parseRejectsEmptyCsv() {
        assertThatThrownBy(() -> codec.parse(""))
                .isInstanceOf(RecipeException.class)
                .satisfies(ex -> {
                    RecipeException recipeEx = (RecipeException) ex;
                    assertThat(recipeEx.getCode()).isEqualTo(RecipeErrorCode.SEMANTICS_IMPORT_INVALID_CSV);
                });
    }

    @Test
    void parseRejectsMissingRequiredHeader() {
        String csv =
                "tag_code,signal_role\n"
                + "TEMP_C,PV\n";
        assertThatThrownBy(() -> codec.parse(csv))
                .isInstanceOf(RecipeException.class)
                .satisfies(ex -> {
                    RecipeException recipeEx = (RecipeException) ex;
                    assertThat(recipeEx.getCode()).isEqualTo(RecipeErrorCode.SEMANTICS_IMPORT_INVALID_CSV);
                    assertThat(recipeEx.getMessage()).contains("equipment_business_id");
                });
    }

    @Test
    void parseRejectsUnclosedQuotedField() {
        String csv =
                "tag_code,equipment_business_id,equipment_id,equipment_label,signal_role,control_effects_json,operating_notes\n"
                + "\"TEMP_C,PV\n";
        assertThatThrownBy(() -> codec.parse(csv))
                .isInstanceOf(RecipeException.class)
                .satisfies(ex -> {
                    RecipeException recipeEx = (RecipeException) ex;
                    assertThat(recipeEx.getCode()).isEqualTo(RecipeErrorCode.SEMANTICS_IMPORT_INVALID_CSV);
                    assertThat(recipeEx.getMessage()).containsIgnoringCase("unclosed");
                });
    }

    @Test
    void parseValidMinimalRow() {
        String csv =
                "tag_code,equipment_business_id,equipment_id,equipment_label,signal_role,control_effects_json,operating_notes\n"
                + "TEMP_C,,,,PV,[],note\n";
        List<TagSemanticsCsvCodec.ParsedRow> rows = codec.parse(csv);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().request().tagCode()).isEqualTo("TEMP_C");
        assertThat(rows.getFirst().request().signalRole()).isEqualTo("PV");
    }
}