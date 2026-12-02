package com.factory.central.logbook.service;

import com.factory.central.logbook.LogbookProperties;
import com.factory.central.logbook.persistence.LogbookMonitorJdbcRepository;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ExportReadingRow;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.LogbookExportCountResponse;
import com.factory.central.logbook.web.dto.LogbookMonitorDtos.ValidatedScope;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class LogbookExportService {

    private final LogbookMonitorJdbcRepository monitorRepository;
    private final LogbookCsvWriter csvWriter;
    private final LogbookProperties properties;
    private final TransactionTemplate readOnlyTransactionTemplate;

    public LogbookExportService(
            LogbookMonitorJdbcRepository monitorRepository,
            LogbookCsvWriter csvWriter,
            LogbookProperties properties,
            PlatformTransactionManager transactionManager) {
        this.monitorRepository = monitorRepository;
        this.csvWriter = csvWriter;
        this.properties = properties;
        this.readOnlyTransactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate.setReadOnly(true);
    }

    @Transactional(readOnly = true)
    public LogbookExportCountResponse countExport(ValidatedScope scope) {
        long count = monitorRepository.countExportRows(scope.siteId(), scope.lineId(), scope.from(), scope.to());
        return new LogbookExportCountResponse(
                count, scope.siteId(), scope.lineId(), scope.from(), scope.to());
    }

    public void streamExport(ValidatedScope scope, OutputStream outputStream) throws IOException {
        try (Writer writer = new BufferedWriter(new OutputStreamWriter(outputStream, StandardCharsets.UTF_8))) {
            csvWriter.writeBomAndHeader(outputStream, writer);
            writer.flush();

            Instant cursorRecordedAt = null;
            UUID cursorId = null;
            int pageSize = properties.getExport().getPageSize();

            while (true) {
                final Instant pageCursorRecordedAt = cursorRecordedAt;
                final UUID pageCursorId = cursorId;

                List<ExportReadingRow> page = readOnlyTransactionTemplate.execute(
                        status -> monitorRepository.findExportPage(
                                scope.siteId(),
                                scope.lineId(),
                                scope.from(),
                                scope.to(),
                                pageCursorRecordedAt,
                                pageCursorId,
                                pageSize));

                if (page == null || page.isEmpty()) {
                    break;
                }

                for (ExportReadingRow row : page) {
                    csvWriter.writeRow(writer, row);
                }
                writer.flush();

                if (page.size() < pageSize) {
                    break;
                }
                ExportReadingRow last = page.get(page.size() - 1);
                cursorRecordedAt = last.recordedAt();
                cursorId = last.readingId();
            }
        }
    }

    public static String exportFilename(String siteId, String lineId) {
        String safeSite = LogbookQrService.safeFilenameSegment(siteId);
        if (lineId == null || lineId.isBlank()) {
            return "logbook-readings-" + safeSite + ".csv";
        }
        return "logbook-readings-" + safeSite + "-" + LogbookQrService.safeFilenameSegment(lineId) + ".csv";
    }
}