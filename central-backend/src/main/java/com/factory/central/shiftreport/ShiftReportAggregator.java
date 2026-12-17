package com.factory.central.shiftreport;

import com.factory.central.command.read.ShiftCommandAuditReadPort;
import com.factory.central.ingestion.read.ShiftTelemetryReadPort;
import com.factory.central.ingestion.read.ShiftTelemetryReadPort.TagTimestampKey;
import com.factory.central.logbook.shiftread.ShiftLogbookWindowPort;
import com.factory.central.recipe.shiftread.ShiftRecipeWindowPort;
import com.factory.central.shiftreport.ShiftReportDtos.AlarmNow;
import com.factory.central.shiftreport.ShiftReportDtos.BatchSection;
import com.factory.central.shiftreport.ShiftReportDtos.CommandFailure;
import com.factory.central.shiftreport.ShiftReportDtos.CommandsSection;
import com.factory.central.shiftreport.ShiftReportDtos.CorrectionItem;
import com.factory.central.shiftreport.ShiftReportDtos.LogbookSection;
import com.factory.central.shiftreport.ShiftReportDtos.ReadingItem;
import com.factory.central.shiftreport.ShiftReportDtos.RuleOutcomeCount;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportSnapshot;
import com.factory.central.shiftreport.ShiftReportDtos.TagStats;
import com.factory.central.shiftreport.ShiftReportDtos.TelemetrySection;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ShiftReportAggregator {

    private final ShiftTelemetryReadPort telemetry;
    private final ShiftCommandAuditReadPort commands;
    private final ShiftLogbookWindowPort logbook;
    private final ShiftRecipeWindowPort recipe;
    private final ShiftReportPiiSanitizer pii;
    private final ShiftReportProperties properties;
    private final java.time.Clock clock;

    public ShiftReportAggregator(
            ShiftTelemetryReadPort telemetry,
            ShiftCommandAuditReadPort commands,
            ShiftLogbookWindowPort logbook,
            ShiftRecipeWindowPort recipe,
            ShiftReportPiiSanitizer pii,
            ShiftReportProperties properties,
            java.time.Clock clock) {
        this.telemetry = telemetry;
        this.commands = commands;
        this.logbook = logbook;
        this.recipe = recipe;
        this.pii = pii;
        this.properties = properties;
        this.clock = clock;
    }

    public ShiftReportSnapshot aggregate(
            String siteId, String lineId, String timezone, Instant windowStart, Instant windowEnd) {
        var summary = telemetry.summarizeWindow(siteId, lineId, windowStart, windowEnd, properties.getMaxTags());
        var alarms = telemetry.readLiveAlarmSnapshot(siteId, lineId).stream()
                .map(a -> new AlarmNow(
                        a.tagCode(), a.numericValue(), a.alarmFrozen(), a.sampleTimestamp(), a.observedAt()))
                .toList();
        var cmd = commands.summarizeWindow(siteId, lineId, windowStart, windowEnd, 20);
        var readings = logbook.findReadings(siteId, lineId, windowStart, windowEnd, properties.getMaxReadings());
        var corrections = logbook.findCorrections(siteId, lineId, windowStart, windowEnd, properties.getMaxReadings());
        Duration lookback = Duration.ofHours(properties.getDiscrepancyLookbackHours());
        List<TagTimestampKey> lookups = new ArrayList<>();
        for (var r : readings) {
            if (!r.adhoc() && r.linkedTagCode() != null && r.valueNumeric() != null && r.discrepancyDelta() != null) {
                lookups.add(new TagTimestampKey(r.linkedTagCode(), r.recordedAt()));
            }
        }
        var nearest = telemetry.findNearestGoodNumericSamples(siteId, lineId, lookups, lookback);
        int discrepancies = 0;
        List<ReadingItem> readingItems = new ArrayList<>();
        for (var r : readings) {
            boolean disc = false;
            if (!r.adhoc() && r.linkedTagCode() != null && r.valueNumeric() != null && r.discrepancyDelta() != null) {
                disc = nearest.stream()
                        .filter(n -> n.tagCode().equals(r.linkedTagCode()) && n.recordedAt().equals(r.recordedAt()))
                        .findFirst()
                        .map(n -> Math.abs(r.valueNumeric() - n.numericValue()) > r.discrepancyDelta())
                        .orElse(false);
                if (disc) {
                    discrepancies++;
                }
            }
            readingItems.add(new ReadingItem(
                    r.readingId(),
                    r.parameterId(),
                    r.adhoc(),
                    pii.scrub(r.name()),
                    pii.scrub(r.unit()),
                    r.valueNumeric(),
                    r.linkedTagCode(),
                    disc,
                    r.recordedAt()));
        }
        int adhoc = (int) readings.stream().filter(ShiftLogbookWindowPort.ShiftLogbookReadingRow::adhoc).count();
        List<BatchSection> batches = recipe
                .summarize(siteId, lineId, windowStart, windowEnd, properties.getMaxBatches(), 1000)
                .stream()
                .map(b -> new BatchSection(
                        b.batchId(),
                        b.batchCode(),
                        b.status(),
                        b.outcomeGrade(),
                        b.phaseCode(),
                        b.ruleOutcomes().stream()
                                .map(ro -> new RuleOutcomeCount(ro.mode(), ro.outcome(), ro.count()))
                                .toList()))
                .toList();
        return new ShiftReportSnapshot(
                siteId,
                lineId,
                timezone,
                windowStart,
                windowEnd,
                clock.instant(),
                new TelemetrySection(
                        summary.tags().stream()
                                .map(t -> new TagStats(
                                        t.tagCode(),
                                        t.sampleCount(),
                                        t.min(),
                                        t.max(),
                                        t.avg(),
                                        t.badQualityCount()))
                                .toList(),
                        summary.totalBadQualityCount(),
                        summary.truncated(),
                        alarms),
                new CommandsSection(
                        cmd.total(),
                        cmd.byStatus(),
                        cmd.byOriginType(),
                        cmd.failures().stream()
                                .map(f -> new CommandFailure(
                                        f.commandId(),
                                        f.tagCode(),
                                        f.status(),
                                        f.originType(),
                                        f.batchRunId(),
                                        f.recipeRuleId(),
                                        f.proposalId(),
                                        f.aiSuggestionId(),
                                        f.createdAt()))
                                .toList()),
                new LogbookSection(
                        readings.size(),
                        adhoc,
                        corrections.size(),
                        discrepancies,
                        readingItems,
                        corrections.stream()
                                .map(c -> new CorrectionItem(
                                        c.correctionId(), c.action(), pii.scrub(c.name()), c.correctedAt()))
                                .toList()),
                batches);
    }

    public ZoneId requireZone(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (Exception ex) {
            throw new ShiftReportException(
                    ShiftReportErrorCode.SHIFT_TIMEZONE_INVALID,
                    "Invalid site timezone: " + timezone,
                    org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY);
        }
    }
}