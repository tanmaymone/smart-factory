package com.factory.central.logbook.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M52")
class ReadingValueParserTest {

    private final ReadingValueParser parser = new ReadingValueParser();

    @Test
    void acceptsFiniteNumeric() {
        assertThat(parser.requireFiniteNumeric("42.5", "v")).isEqualTo(42.5);
        assertThat(parser.requireFiniteNumeric("Normal", "v")).isNull();
    }

    @Test
    void rejectsNonFiniteTokens() {
        assertThatThrownBy(() -> parser.requireFiniteNumeric("NaN", "v"))
                .isInstanceOf(LogbookException.class)
                .extracting("code")
                .isEqualTo(LogbookErrorCode.INVALID_NUMERIC_VALUE);
        assertThatThrownBy(() -> parser.requireFiniteNumeric("Infinity", "v"))
                .isInstanceOf(LogbookException.class);
    }
}