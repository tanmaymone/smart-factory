package com.factory.central.logbook.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ExportReadingRow;
import com.github.f4b6a3.uuid.UuidCreator;
import java.io.ByteArrayOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("SF-M55")
class LogbookCsvWriterTest {

  private final LogbookCsvWriter writer = new LogbookCsvWriter();

  @Test
  void sfM5504Utf8BomFormulaNeutralizationAndNegativeNumericPreserved() throws Exception {
    assertThat(LogbookCsvWriter.neutralizeFormula("=SUM(A1)")).isEqualTo("'=SUM(A1)");
    assertThat(LogbookCsvWriter.neutralizeFormula("+cmd")).isEqualTo("'+cmd");
    assertThat(LogbookCsvWriter.neutralizeFormula("-cmd")).isEqualTo("'-cmd");
    assertThat(LogbookCsvWriter.cellValueText("-12.5", -12.5))
        .isEqualTo("-12.5");
    assertThat(LogbookCsvWriter.cellValueText("\t-12.5", -12.5))
        .isEqualTo("'\t-12.5");

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    try (Writer w = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
      writer.writeBomAndHeader(out, w);
      writer.writeRow(
          w,
          row("=Area", "@param", "-evil", "\tpayload", "\rpayload", "+cmd", -12.5));
      w.flush();
    }
    byte[] bytes = out.toByteArray();
    assertThat(bytes[0]).isEqualTo((byte) 0xEF);
    assertThat(bytes[1]).isEqualTo((byte) 0xBB);
    assertThat(bytes[2]).isEqualTo((byte) 0xBF);
    String csv = new String(bytes, StandardCharsets.UTF_8);
    assertThat(csv).contains(",-12.5,");
    assertThat(csv).contains("'=Area");
    assertThat(csv).contains("'@param");
  }

  private static ExportReadingRow row(
      String area,
      String parameter,
      String valueText,
      String tabPayload,
      String crPayload,
      String plusPayload,
      double numeric) {
    return new ExportReadingRow(
        UuidCreator.getTimeOrderedEpoch(),
        "INDORE",
        "LINE-01",
        area,
        "EQ-1",
        parameter,
        "u",
        false,
        0d,
        100d,
        valueText,
        numeric,
        "op@factory.com",
        Instant.parse("2026-06-01T10:00:00Z"),
        null,
        false,
        null,
        null);
  }
}