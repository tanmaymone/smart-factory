package com.factory.central.logbook.excel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

@Component
public class CatalogXlsxWriter {

    private static final String[] HEADERS =
            {"equipment_id", "area", "parameter", "unit", "min_value", "max_value"};

    public byte[] template() throws IOException {
        return writeRows(List.of());
    }

    public byte[] exportRows(List<CatalogXlsxRow> rows) throws IOException {
        return writeRows(rows);
    }

    private byte[] writeRows(List<CatalogXlsxRow> rows) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Catalog");
            Row header = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                header.createCell(i).setCellValue(HEADERS[i]);
            }
            int rowIdx = 1;
            for (CatalogXlsxRow row : rows) {
                Row data = sheet.createRow(rowIdx++);
                data.createCell(0).setCellValue(row.equipmentId());
                data.createCell(1).setCellValue(row.area());
                data.createCell(2).setCellValue(row.parameter());
                data.createCell(3).setCellValue(nullToEmpty(row.unit()));
                setNumericCell(data, 4, row.minValue());
                setNumericCell(data, 5, row.maxValue());
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private static void setNumericCell(Row row, int col, Double value) {
        if (value == null) {
            row.createCell(col).setBlank();
            return;
        }
        row.createCell(col).setCellValue(value);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}