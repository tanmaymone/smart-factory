package com.factory.central.report.export;

import java.io.OutputStream;
import java.time.ZoneId;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Component;

@Component
public class ReportXlsxExporter {

    public void write(OutputStream out, ReportExportData data, ZoneId zone, byte[] logo) {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100)) {
            var sheet = wb.createSheet("Report");
            int r = 0;
            var ctx = data.context();
            sheet.createRow(r++).createCell(0).setCellValue("Doc No: " + nullToEmpty(ctx.docNo()));
            sheet.createRow(r++).createCell(0).setCellValue("Rev: " + ctx.revNo());
            sheet.createRow(r++).createCell(0).setCellValue("Plant: " + nullToEmpty(ctx.plantName()));
            sheet.createRow(r++).createCell(0).setCellValue("Caption: " + ctx.caption());
            sheet.createRow(r++).createCell(0).setCellValue("Interval: " + ctx.resolvedInterval());
            wb.write(out);
            wb.dispose();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String nullToEmpty(String v) {
        return v == null ? "" : v;
    }
}