package com.factory.central.logbook.excel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

@Tag("SF-M51")
class CatalogXlsxParserTest {

    private CatalogXlsxParser parser;

    @BeforeEach
    void setUp() {
        LogbookProperties properties = new LogbookProperties();
        properties.getCatalog().setMaxRows(3);
        properties.getCatalog().setMaxUploadBytes(1_000_000);
        parser = new CatalogXlsxParser(properties);
    }

    @Test
    void rejectsRowLevelValidationWithoutPartialWrites() throws Exception {
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"EQ-1", "Area-A", "P1", "bar", "1", "10"},
                new String[] {"", "Area-A", "P2", "bar", "1", "10"},
                new String[] {"EQ-2", "Area-A", "P3", "bar", "10", "1"}));
        assertThatThrownBy(() -> parser.parse(file))
                .isInstanceOf(LogbookException.class)
                .satisfies(ex -> {
                    LogbookException le = (LogbookException) ex;
                    assertThat(le.getCode()).isEqualTo("CATALOG_VALIDATION_FAILED");
                    assertThat(le.getFieldErrors()).anyMatch(f -> f.field().equals("row[3].equipment_id"));
                    assertThat(le.getFieldErrors()).anyMatch(f -> f.field().equals("row[4].min_value"));
                });
    }

    @Test
    void rejectsRowLimit() throws Exception {
        MockMultipartFile file = CatalogXlsxTestSupport.multipart(List.of(
                new String[] {"EQ-1", "A", "P1", "u", "1", "2"},
                new String[] {"EQ-2", "A", "P2", "u", "1", "2"},
                new String[] {"EQ-3", "A", "P3", "u", "1", "2"},
                new String[] {"EQ-4", "A", "P4", "u", "1", "2"}));
        assertThatThrownBy(() -> parser.parse(file))
                .isInstanceOf(LogbookException.class)
                .extracting(ex -> ((LogbookException) ex).getCode())
                .isEqualTo("CATALOG_ROW_LIMIT_EXCEEDED");
    }
}