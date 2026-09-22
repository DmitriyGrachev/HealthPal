package com.fit.fitnessapp.workout.adapter.out;

import com.fit.fitnessapp.workout.*;
import com.fit.fitnessapp.workout.application.service.WorkoutJournalService;
import com.fit.fitnessapp.workout.application.port.in.WorkoutQueryUseCase;
import com.fit.fitnessapp.workout.application.infrastructure.WorkoutSummaryDto;
import com.fit.fitnessapp.workout.application.infrastructure.WorkoutSummaryWeeklyDto;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.math.BigDecimal;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.stream.Collectors;

/** Keeps existing report APIs consistent with the journal and explicit exclusions. */
@Component @Primary
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class WorkoutJournalStatsAdapter implements WorkoutDailyApi, WorkoutWeeklyApi, WorkoutMonthlyApi, WorkoutQueryUseCase {
    private final WorkoutJournal journal;
    private final OwnerContextQuery owners;
    private final Clock clock;
    public WorkoutJournalStatsAdapter(WorkoutJournal journal, OwnerContextQuery owners, Clock clock) {
        this.journal = journal; this.owners = owners; this.clock = clock;
    }

    @Override public List<WorkoutSummaryDto> getAllWorkoutSummaryByUser(Long owner) {
        return journal.history(owner).stream().filter(e -> e.counted() && !e.draft().exercises().isEmpty())
                .sorted(Comparator.comparing((WorkoutJournal.Entry e) -> e.draft().date()).reversed().thenComparing(WorkoutJournal.Entry::key))
                .map(e -> {
                    var totals = WorkoutJournalService.summarize(e.draft().date(), List.of(e));
                    return WorkoutSummaryDto.builder().id(e.editable() ? null : Long.valueOf(e.key().substring(14))).key(e.key())
                            .date(e.draft().date().atStartOfDay()).totalExercises(e.draft().exercises().size()).totalSets(totals.sets())
                            .totalVolume(totals.knownVolumeKg().doubleValue()).exerciseNamesPreview(e.draft().exercises().stream()
                                    .map(WorkoutDraft.Exercise::name).distinct().collect(Collectors.joining(", "))).build();
                }).toList();
    }
    private LocalDate today(Long owner) { return LocalDate.now(clock.withZone(ZoneId.of(owners.read(owner).timeZone()))); }
    @Override public List<WorkoutSummaryWeeklyDto> getAllWorkoutSummaryThisWeek(Long owner) {
        LocalDate monday = today(owner).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return exercises(owner, monday, monday.plusDays(6));
    }
    @Override public List<WorkoutSummaryWeeklyDto> getWorkoutSummaryLastTwoWeeks(Long owner) {
        LocalDate monday = today(owner).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return exercises(owner, monday.minusWeeks(1), monday.plusDays(6));
    }
    @Override public List<WorkoutSummaryWeeklyDto> getWorkoutSummaryThisMonth(Long owner) {
        var month = YearMonth.from(today(owner));
        return exercises(owner, month.atDay(1), month.atEndOfMonth());
    }
    private List<WorkoutSummaryWeeklyDto> exercises(Long owner, LocalDate from, LocalDate to) {
        record Group(String name, LocalDate monday) {}
        Map<Group, List<WorkoutDraft.StrengthSet>> groups = new HashMap<>();
        for (var entry : journal.list(owner, from, to)) if (entry.counted()) for (var exercise : entry.draft().exercises())
            groups.computeIfAbsent(new Group(exercise.name(), entry.draft().date().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))), k -> new ArrayList<>()).addAll(exercise.sets());
        return groups.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.comparing(Group::name).thenComparing(Group::monday)))
                .map(e -> WorkoutSummaryWeeklyDto.builder().exerciseName(e.getKey().name()).date(e.getKey().monday().atStartOfDay())
                        .totalReps(e.getValue().stream().mapToLong(WorkoutDraft.StrengthSet::reps).sum())
                        .totalWeight(e.getValue().stream().map(WorkoutDraft.StrengthSet::weightKg).filter(Objects::nonNull)
                                .reduce(BigDecimal.ZERO, BigDecimal::add).doubleValue()).build()).toList();
    }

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
