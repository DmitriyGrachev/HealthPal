package com.fit.fitnessapp.workout.adapter.out;

import com.fit.fitnessapp.workout.*;
import com.fit.fitnessapp.workout.application.service.WorkoutJournalService;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/** Keeps existing report APIs consistent with the journal and explicit exclusions. */
@Component @Primary
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class WorkoutJournalStatsAdapter implements WorkoutDailyApi, WorkoutWeeklyApi, WorkoutMonthlyApi {
    private final WorkoutJournal journal;
    public WorkoutJournalStatsAdapter(WorkoutJournal journal) { this.journal = journal; }

    @Override public WorkoutDailyStatsDto getDailyStats(Long owner, LocalDate date) {
        var total = totals(owner, date, date);
        return new WorkoutDailyStatsDto(date, total.day().countedSessions(), total.day().knownVolumeKg().doubleValue(),
                total.cardioSessions(), Math.toIntExact(total.day().cardioDurationSeconds()), total.calories());
    }
    @Override public WorkoutWeeklyStatsDto getWeeklyStats(Long owner, LocalDate start, LocalDate end) {
        var total = totals(owner, start, end);
        Map<String, Double> byDay = new LinkedHashMap<>();
        total.byDate().forEach((date, volume) -> byDay.merge(date.getDayOfWeek().name(), volume, Double::sum));
        // Legacy weekly/monthly DTOs count strength sessions separately from cardio.
        return new WorkoutWeeklyStatsDto(start, end, total.strengthSessions(), total.day().knownVolumeKg().doubleValue(),
                total.cardioSessions(), Math.toIntExact(total.day().cardioDurationSeconds()), total.calories(), byDay);
    }
    @Override public WorkoutMonthlyStatsDto getMonthlyStats(Long owner, LocalDate start, LocalDate end) {
        var total = totals(owner, start, end);
        Map<String, Double> byDay = new LinkedHashMap<>();
        total.byDate().forEach((date, volume) -> byDay.put(date.toString(), volume));
        double volume = total.day().knownVolumeKg().doubleValue();
        return new WorkoutMonthlyStatsDto(start, end, total.strengthSessions(), volume,
                total.strengthSessions() == 0 ? 0 : volume / total.strengthSessions(), total.cardioSessions(),
                Math.toIntExact(total.day().cardioDurationSeconds()), total.calories(), byDay);
    }
    private Totals totals(Long owner, LocalDate start, LocalDate end) {
        var entries = journal.list(owner, start, end).stream().filter(WorkoutJournal.Entry::counted).toList();
        var day = WorkoutJournalService.summarize(start, entries);
        Map<LocalDate, Double> byDate = new TreeMap<>();
        entries.stream().collect(Collectors.groupingBy(e -> e.draft().date())).forEach((date, values) ->
                byDate.put(date, WorkoutJournalService.summarize(date, values).knownVolumeKg().doubleValue()));
        return new Totals(day, (int) entries.stream().filter(e -> !e.draft().exercises().isEmpty()).count(),
                (int) entries.stream().filter(e -> !e.draft().cardio().isEmpty()).count(),
                entries.stream().map(WorkoutJournal.Entry::reportedCalories).filter(Objects::nonNull).mapToDouble(Number::doubleValue).sum(), byDate);
    }
    private record Totals(WorkoutJournal.Day day, int strengthSessions, int cardioSessions, double calories, Map<LocalDate, Double> byDate) {}
}
