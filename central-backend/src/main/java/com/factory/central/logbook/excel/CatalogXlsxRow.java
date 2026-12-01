package com.factory.central.logbook.excel;

public record CatalogXlsxRow(
        int rowNumber,
        String equipmentId,
        String area,
        String parameter,
        String unit,
        Double minValue,
        Double maxValue) {}