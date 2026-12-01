package com.factory.central.logbook.excel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.mock.web.MockMultipartFile;

public final class CatalogXlsxTestSupport {

    private CatalogXlsxTestSupport() {}

    public static MockMultipartFile multipart(List<String[]> rows) throws IOException {
        return new MockMultipartFile("file", "catalog.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes(rows));
    }

    public static byte[] bytes(List<String[]> rows) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Catalog");
            Row header = sheet.createRow(0);
            String[] headers =
                    {"equipment_id", "area", "parameter", "unit", "min_value", "max_value"};
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            int rowIdx = 1;
            for (String[] row : rows) {
                Row data = sheet.createRow(rowIdx++);
                for (int i = 0; i < row.length; i++) {
                    data.createCell(i).setCellValue(row[i] == null ? "" : row[i]);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }
}