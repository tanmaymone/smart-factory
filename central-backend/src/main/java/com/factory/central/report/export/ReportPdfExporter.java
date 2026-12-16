package com.factory.central.report.export;

import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfWriter;
import java.io.OutputStream;
import java.time.ZoneId;
import org.springframework.stereotype.Component;

@Component
public class ReportPdfExporter {

    public void write(OutputStream out, ReportExportData data, ZoneId zone, byte[] logo) {
        try {
            var ctx = data.context();
            Document doc = new Document();
            PdfWriter.getInstance(doc, out);
            doc.open();
            if (logo != null
                    && logo.length > 0
                    && ctx.formatConfig().showLogo()
                    && ctx.logoPresent()) {
                Image image = Image.getInstance(logo);
                image.scaleToFit(96, 48);
                doc.add(image);
            }
            Font font = FontFactory.getFont(FontFactory.HELVETICA, 10);
            doc.add(new Paragraph("Doc No: " + ctx.docNo(), font));
            doc.add(new Paragraph("Rev. No: " + ctx.revNo(), font));
            doc.add(new Paragraph("Plant: " + ctx.plantName(), font));
            doc.add(new Paragraph("Caption: " + ctx.caption(), font));
            doc.add(new Paragraph("Interval: " + ctx.resolvedInterval(), font));
            for (var row : data.manualRows()) {
                doc.add(new Paragraph(
                        row.recordedAt()
                                + " "
                                + row.equipmentBusinessId()
                                + " "
                                + (row.parameterId() != null ? row.parameterName() : row.adhocName())
                                + " "
                                + row.valueText(),
                        font));
            }
            doc.add(new Paragraph("Page 1 of 1", font));
            doc.close();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}