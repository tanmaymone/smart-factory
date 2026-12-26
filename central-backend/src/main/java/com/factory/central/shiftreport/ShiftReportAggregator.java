package com.factory.central.shiftreport;

import com.factory.central.command.read.ShiftCommandAuditReadPort;
import com.factory.central.ingestion.read.ShiftTelemetryReadPort;
import com.factory.central.recipe.shiftread.ShiftRecipeWindowPort;
import com.factory.central.shiftreport.ShiftReportDtos.AlarmNow;
import com.factory.central.shiftreport.ShiftReportDtos.CommandFailure;
import com.factory.central.shiftreport.ShiftReportDtos.CommandsSection;
import com.factory.central.shiftreport.ShiftReportDtos.OutcomeCount;
import com.factory.central.shiftreport.ShiftReportDtos.RecipeSection;
import com.factory.central.shiftreport.ShiftReportDtos.ShiftReportSnapshot;
import com.factory.central.shiftreport.ShiftReportDtos.TagStats;
import com.factory.central.shiftreport.ShiftReportDtos.TelemetrySection;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ShiftReportAggregator {

    private final ShiftTelemetryReadPort telemetry;
    private final ShiftCommandAuditReadPort commands;
    private final ShiftRecipeWindowPort recipe;
    private final ShiftReportProperties properties;
    private final java.time.Clock clock;

    public ShiftReportAggregator(
            ShiftTelemetryReadPort telemetry,
            ShiftCommandAuditReadPort commands,
            ShiftRecipeWindowPort recipe,
            ShiftReportProperties properties,
            java.time.Clock clock) {
        this.telemetry = telemetry;
        this.commands = commands;
        this.recipe = recipe;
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
        List<RecipeSection> recipes = recipe
                .summarize(siteId, lineId, windowStart, windowEnd, properties.getMaxBatches(), 1000)
                .stream()
                .map(r -> new RecipeSection(
                        r.recipeId(),
                        r.recipeCode(),
                        r.live(),
                        r.outcomes().stream()
                                .map(o -> new OutcomeCount(o.outcome(), o.count()))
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
                recipes);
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