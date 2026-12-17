package com.factory.central.shiftreport;

import com.factory.central.shiftreport.persistence.ShiftReportJdbcRepository.ScheduleRow;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class ShiftReportWindowCalculator {

    public record Window(Instant start, Instant end) {}

    public Optional<Window> latestCompletedWindow(ScheduleRow schedule, ZoneId zone, Instant now, Duration maxLookback) {
        LocalDate day = LocalDate.ofInstant(now, zone);
        for (int i = 0; i <= maxLookback.toDays() + 2; i++) {
            LocalDate candidateDay = day.minusDays(i);
            if (!weekdayEnabled(schedule.weekdayMask(), candidateDay)) {
                continue;
            }
            Window w = windowForDay(schedule, zone, candidateDay);
            if (!w.end().isAfter(now)) {
                if (w.end().isBefore(now.minus(maxLookback))) {
                    continue;
                }
                return Optional.of(w);
            }
        }
        return Optional.empty();
    }

    public Window windowForDay(ScheduleRow schedule, ZoneId zone, LocalDate day) {
        ZonedDateTime start = ZonedDateTime.of(day, schedule.localStart(), zone);
        LocalDate endDay = schedule.localEnd().isAfter(schedule.localStart()) ? day : day.plusDays(1);
        ZonedDateTime end = ZonedDateTime.of(endDay, schedule.localEnd(), zone);
        if (!end.isAfter(start)) {
            end = end.plusDays(1);
        }
        return new Window(start.toInstant(), end.toInstant());
    }

    private static boolean weekdayEnabled(int mask, LocalDate day) {
        int bit = 1 << (day.getDayOfWeek().getValue() - 1);
        return (mask & bit) != 0;
    }
}