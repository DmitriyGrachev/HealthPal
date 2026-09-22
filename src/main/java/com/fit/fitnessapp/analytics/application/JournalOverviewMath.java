package com.fit.fitnessapp.analytics.application;
import com.fit.fitnessapp.api.journal.JournalOverviewQuery.*;
import java.util.*;
import java.math.*;
import java.util.function.Function;
public final class JournalOverviewMath {
    private JournalOverviewMath() {}
    public static Summary aggregate(List<Day> days){
        var food=days.stream().map(Day::nutrition).toList();
        var totals=new Nutrients(sum(food,f->f.values().kcal()),sum(food,f->f.values().proteinG()),sum(food,f->f.values().fatG()),sum(food,f->f.values().carbsG()));
        var origins=new TreeMap<String,Integer>();food.forEach(f->f.origins().forEach((key,value)->origins.merge(key,value,Integer::sum)));
        return new Summary(new Food(food.stream().mapToInt(DailyFood::meals).sum(),food.stream().mapToInt(DailyFood::lines).sum(),(int)food.stream().filter(f->f.meals()>0).count(),(int)food.stream().filter(DailyFood::complete).count(),totals,
            average(food,f->f.values().kcal()),average(food,f->f.values().proteinG()),average(food,f->f.values().fatG()),average(food,f->f.values().carbsG()),origins),training(days.stream().map(Day::training).toList()));
    }
    private static Nutrient sum(List<DailyFood> days,Function<DailyFood,Nutrient> get){return new Nutrient(days.stream().map(get).map(Nutrient::knownTotal).reduce(BigDecimal.ZERO,BigDecimal::add),days.stream().map(get).mapToInt(Nutrient::missingLines).sum());}
    private static Average average(List<DailyFood> days,Function<DailyFood,Nutrient> get){
        var complete=days.stream().filter(DailyFood::complete).filter(day->get.apply(day).missingLines()==0).toList();
        return new Average(complete.isEmpty()?null:sum(complete,get).knownTotal().divide(BigDecimal.valueOf(complete.size()),3,RoundingMode.HALF_UP),complete.size());
    }
    public static Training training(List<Training> days){
        var exercises=new TreeMap<String,Exercise>();
        days.forEach(day->day.exercises().forEach(e->exercises.merge(e.name(),e,(a,b)->new Exercise(a.name(),a.sets()+b.sets(),a.reps()+b.reps(),a.knownVolumeKg().add(b.knownVolumeKg()),a.unknownWeightSets()+b.unknownWeightSets()))));
        return new Training(days.stream().mapToInt(Training::sessions).sum(),days.stream().mapToInt(Training::sets).sum(),days.stream().map(Training::knownVolumeKg).reduce(BigDecimal.ZERO,BigDecimal::add),days.stream().mapToInt(Training::unknownWeightSets).sum(),days.stream().mapToLong(Training::cardioSeconds).sum(),days.stream().mapToInt(Training::nativeSessions).sum(),days.stream().mapToInt(Training::importedSessions).sum(),days.stream().mapToInt(Training::excluded).sum(),List.copyOf(exercises.values()));
    }
}
