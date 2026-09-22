package com.fit.fitnessapp.api.journal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
/** Deterministic, owner-scoped own/Jefit data. Never includes live provider nutrition. */
public interface JournalOverviewQuery {
    record Nutrient(BigDecimal knownTotal,int missingLines) {}
    record Nutrients(Nutrient kcal,Nutrient proteinG,Nutrient fatG,Nutrient carbsG) {}
    record DailyFood(int meals,int lines,boolean complete,Nutrients values,Map<String,Integer> origins) {}
    record Exercise(String name,int sets,int reps,BigDecimal knownVolumeKg,int unknownWeightSets) {}
    record Training(int sessions,int sets,BigDecimal knownVolumeKg,int unknownWeightSets,long cardioSeconds,int nativeSessions,int importedSessions,int excluded,List<Exercise> exercises) {}
    record Source(String kind,String key,String version,String origin) {}
    record Day(LocalDate date,DailyFood nutrition,Training training,List<Source> sources) {}
    record Average(BigDecimal value,int days) {}
    record Food(int meals,int lines,int recordedDays,int completeDays,Nutrients totals,Average kcalAverage,Average proteinAverage,Average fatAverage,Average carbsAverage,Map<String,Integer> origins) {}
    record Summary(Food nutrition,Training training) {}
    record Snapshot(LocalDate fromDate,LocalDate toDate,String timeZone,String fingerprint,int days,Summary summary,List<Day> dayRows) {}
    Snapshot read(Long owner,LocalDate from,LocalDate to);
}
