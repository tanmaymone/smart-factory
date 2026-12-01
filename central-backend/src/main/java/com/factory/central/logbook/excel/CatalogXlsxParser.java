package com.factory.central.logbook.excel;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.domain.LogbookErrorCode;
import com.factory.central.logbook.domain.LogbookErrorResponse;
import com.factory.central.logbook.domain.LogbookException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class CatalogXlsxParser {

    private static final String[] REQUIRED_HEADERS =
            {"equipment_id", "area", "parameter", "unit", "min_value", "max_value"};
    private static final byte[] ZIP_MAGIC = new byte[] {(byte) 0x50, (byte) 0x4B};

    private final LogbookProperties properties;

    public CatalogXlsxParser(LogbookProperties properties) {
        this.properties = properties;
    }

    public List<CatalogXlsxRow> parse(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_FILE_EMPTY, "Catalog file is empty", HttpStatus.BAD_REQUEST);
        }
        long size = file.getSize();
        if (size > properties.getCatalog().getMaxUploadBytes()) {
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_FILE_TOO_LARGE,
                    "Catalog file exceeds maximum upload size",
                    HttpStatus.PAYLOAD_TOO_LARGE);
        }
        byte[] bytes = readBytes(file, size);
        assertZipMagic(bytes);
        configureZipSecure();
        try (InputStream in = new ByteArrayInputStream(bytes);
                XSSFWorkbook workbook = new XSSFWorkbook(in)) {
            Sheet sheet = workbook.getNumberOfSheets() > 0 ? workbook.getSheetAt(0) : null;
            if (sheet == null) {
                throw new LogbookException(
                        LogbookErrorCode.CATALOG_FILE_INVALID,
                        "Catalog workbook has no sheets",
                        HttpStatus.BAD_REQUEST);
            }
            Map<String, Integer> headerIndex = readHeaders(sheet.getRow(0));
            List<CatalogXlsxRow> rawRows = readDataRows(sheet, headerIndex);
            if (rawRows.isEmpty()) {
                throw new LogbookException(
                        LogbookErrorCode.CATALOG_EMPTY_DATA,
                        "Catalog sheet has no data rows",
                        HttpStatus.BAD_REQUEST);
            }
            if (rawRows.size() > properties.getCatalog().getMaxRows()) {
                throw new LogbookException(
                        LogbookErrorCode.CATALOG_ROW_LIMIT_EXCEEDED,
                        "Catalog row count exceeds limit",
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
            validateAllRows(rawRows);
            return List.copyOf(rawRows);
        } catch (LogbookException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_FILE_INVALID,
                    "Catalog file is not a valid .xlsx",
                    HttpStatus.BAD_REQUEST);
        } catch (Exception ex) {
            String message = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase(Locale.ROOT);
            if (message.contains("zip bomb") || message.contains("ratio")) {
                throw new LogbookException(
                        LogbookErrorCode.CATALOG_ZIP_BOMB_REJECTED,
                        "Catalog .xlsx rejected by zip security limits",
                        HttpStatus.UNPROCESSABLE_ENTITY);
            }
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_FILE_INVALID,
                    "Catalog file is not a valid .xlsx",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private static byte[] readBytes(MultipartFile file, long size) {
        try {
            if (size >= 0 && size <= Integer.MAX_VALUE) {
                return file.getBytes();
            }
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_FILE_TOO_LARGE,
                    "Catalog file exceeds maximum upload size",
                    HttpStatus.PAYLOAD_TOO_LARGE);
        } catch (IOException ex) {
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_FILE_INVALID,
                    "Failed to read catalog upload",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private void configureZipSecure() {
        LogbookProperties.Catalog catalog = properties.getCatalog();
        ZipSecureFile.setMinInflateRatio(catalog.getZipMinInflateRatio());
        ZipSecureFile.setMaxEntrySize(catalog.getZipMaxEntryBytes());
        ZipSecureFile.setMaxTextSize(catalog.getZipMaxTextSize());
    }

    private static void assertZipMagic(byte[] bytes) {
        if (bytes.length < 2 || bytes[0] != ZIP_MAGIC[0] || bytes[1] != ZIP_MAGIC[1]) {
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_FILE_INVALID,
                    "Catalog file is not a valid .xlsx",
                    HttpStatus.BAD_REQUEST);
        }
    }

    private Map<String, Integer> readHeaders(Row headerRow) {
        if (headerRow == null) {
            throw headerError(List.of());
        }
        DataFormatter formatter = new DataFormatter();
        Map<String, Integer> found = new HashMap<>();
        for (Cell cell : headerRow) {
            String name = formatter.formatCellValue(cell).trim().toLowerCase(Locale.ROOT);
            if (!name.isEmpty()) {
                found.put(name, cell.getColumnIndex());
            }
        }
        List<LogbookErrorResponse.FieldErrorDetail> missing = new ArrayList<>();
        for (String required : REQUIRED_HEADERS) {
            if (!found.containsKey(required)) {
                missing.add(new LogbookErrorResponse.FieldErrorDetail(required, "header column is required"));
            }
        }
        if (!missing.isEmpty()) {
            throw headerError(missing);
        }
        Map<String, Integer> index = new LinkedHashMap<>();
        for (String required : REQUIRED_HEADERS) {
            index.put(required, found.get(required));
        }
        return index;
    }

    private static LogbookException headerError(List<LogbookErrorResponse.FieldErrorDetail> fields) {
        return new LogbookException(
                LogbookErrorCode.CATALOG_INVALID_HEADERS,
                "Catalog .xlsx is missing required columns",
                HttpStatus.BAD_REQUEST,
                fields);
    }

    private List<CatalogXlsxRow> readDataRows(Sheet sheet, Map<String, Integer> headerIndex) {
        DataFormatter formatter = new DataFormatter();
        List<CatalogXlsxRow> rows = new ArrayList<>();
        int lastRow = sheet.getLastRowNum();
        for (int i = 1; i <= lastRow; i++) {
            Row row = sheet.getRow(i);
            if (row == null || isRowBlank(row, headerIndex, formatter)) {
                continue;
            }
            String equipmentId = cellText(row, headerIndex.get("equipment_id"), formatter);
            String area = cellText(row, headerIndex.get("area"), formatter);
            String parameter = cellText(row, headerIndex.get("parameter"), formatter);
            String unit = cellText(row, headerIndex.get("unit"), formatter);
            Double minValue = cellDouble(row, headerIndex.get("min_value"));
            Double maxValue = cellDouble(row, headerIndex.get("max_value"));
            rows.add(new CatalogXlsxRow(i + 1, equipmentId, area, parameter, unit, minValue, maxValue));
        }
        return rows;
    }

    private static boolean isRowBlank(Row row, Map<String, Integer> headerIndex, DataFormatter formatter) {
        for (Integer col : headerIndex.values()) {
            if (!cellText(row, col, formatter).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String cellText(Row row, int col, DataFormatter formatter) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        return formatter.formatCellValue(cell).trim();
    }

    private static Double cellDouble(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null || cell.getCellType() == org.apache.poi.ss.usermodel.CellType.BLANK) {
            return null;
        }
        return switch (cell.getCellType()) {
            case NUMERIC -> cell.getNumericCellValue();
            case STRING -> parseDouble(cell.getStringCellValue().trim());
            default -> null;
        };
    }

    private static Double parseDouble(String raw) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private void validateAllRows(List<CatalogXlsxRow> rows) {
        List<LogbookErrorResponse.FieldErrorDetail> errors = new ArrayList<>();
        Map<String, String> equipmentArea = new HashMap<>();
        for (CatalogXlsxRow row : rows) {
            int n = row.rowNumber();
            if (row.equipmentId() == null || row.equipmentId().isBlank()) {
                errors.add(field(n, "equipment_id", "must not be blank"));
            }
            if (row.area() == null || row.area().isBlank()) {
                errors.add(field(n, "area", "must not be blank"));
            }
            if (row.parameter() == null || row.parameter().isBlank()) {
                errors.add(field(n, "parameter", "must not be blank"));
            }
            if (row.minValue() != null && !Double.isFinite(row.minValue())) {
                errors.add(field(n, "min_value", "must be a finite number"));
            }
            if (row.maxValue() != null && !Double.isFinite(row.maxValue())) {
                errors.add(field(n, "max_value", "must be a finite number"));
            }
            if (row.minValue() != null
                    && row.maxValue() != null
                    && Double.isFinite(row.minValue())
                    && Double.isFinite(row.maxValue())
                    && row.minValue() >= row.maxValue()) {
                errors.add(field(n, "min_value", "min_value must be strictly less than max_value"));
            }
            if (row.equipmentId() != null
                    && !row.equipmentId().isBlank()
                    && row.area() != null
                    && !row.area().isBlank()) {
                String key = row.equipmentId().trim();
                String prior = equipmentArea.putIfAbsent(key, row.area().trim());
                if (prior != null && !prior.equals(row.area().trim())) {
                    errors.add(field(n, "area", "equipment_id maps to conflicting area"));
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new LogbookException(
                    LogbookErrorCode.CATALOG_VALIDATION_FAILED,
                    "Catalog .xlsx row validation failed",
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    errors);
        }
    }

    private static LogbookErrorResponse.FieldErrorDetail field(int rowNumber, String column, String message) {
        return new LogbookErrorResponse.FieldErrorDetail("row[" + rowNumber + "]." + column, message);
    }
}