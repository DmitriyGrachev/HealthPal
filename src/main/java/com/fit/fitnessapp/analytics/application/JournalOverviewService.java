package com.fit.fitnessapp.analytics.application;
import com.fit.fitnessapp.api.journal.JournalOverviewQuery;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.nutrition.NutritionJournal;
import com.fit.fitnessapp.workout.WorkoutJournal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class JournalOverviewService implements JournalOverviewQuery {
    private final NutritionJournal nutrition;private final WorkoutJournal workouts;private final OwnerContextQuery owners;private final Clock clock;
    private static final JsonMapper JSON=JsonMapper.builder().build();
    public JournalOverviewService(NutritionJournal nutrition,WorkoutJournal workouts,OwnerContextQuery owners,Clock clock){this.nutrition=nutrition;this.workouts=workouts;this.owners=owners;this.clock=clock;}
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    public Snapshot read(Long owner,LocalDate from,LocalDate to){
        var identity=owners.read(owner);LocalDate today=LocalDate.now(clock.withZone(ZoneId.of(identity.timeZone())));
        if(from==null || to==null || from.isBefore(LocalDate.of(1900,1,1)) || to.isBefore(from) || to.isAfter(today) || ChronoUnit.DAYS.between(from,to)>30)throw new IllegalArgumentException("INVALID_OVERVIEW_PERIOD");
        var rows=new ArrayList<Day>();var raw=new ArrayList<Object>();
        for(var date=from;!date.isAfter(to);date=date.plusDays(1)){
            var food=nutrition.day(owner,date);var training=workouts.day(owner,date);raw.add(List.of(food,training));
            var origins=new TreeMap<String,Integer>();var sources=new ArrayList<Source>();
            for(var meal:food.meals()){origins.merge(meal.origin(),1,Integer::sum);sources.add(new Source("MEAL",meal.id().toString(),Long.toString(meal.version()),meal.origin()));}
            var perEntry=new ArrayList<Training>();
            for(var entry:training.entries()){
                sources.add(new Source("WORKOUT",entry.key(),entry.revision(),entry.origin()));
                if(!entry.counted()){perEntry.add(new Training(0,0,BigDecimal.ZERO,0,0,0,0,1,List.of()));continue;}
                var exercises=new ArrayList<Exercise>();
                for(var exercise:entry.draft().exercises()){
                    BigDecimal volume=BigDecimal.ZERO;int unknown=0,reps=0;
                    for(var set:exercise.sets()){reps+=set.reps();if(set.weightKg()==null)unknown++;else volume=volume.add(set.weightKg().multiply(BigDecimal.valueOf(set.reps())));}
                    exercises.add(new Exercise(exercise.name(),exercise.sets().size(),reps,volume,unknown));
                }
                perEntry.add(new Training(1,exercises.stream().mapToInt(Exercise::sets).sum(),exercises.stream().map(Exercise::knownVolumeKg).reduce(BigDecimal.ZERO,BigDecimal::add),exercises.stream().mapToInt(Exercise::unknownWeightSets).sum(),entry.draft().cardio().stream().mapToLong(c->c.durationSeconds()).sum(),entry.origin().equals("HEALTHPAL")?1:0,entry.origin().equals("HEALTHPAL")?0:1,0,exercises));
            }
            var totals=food.totals();rows.add(new Day(date,new DailyFood(totals.mealCount(),totals.lineCount(),food.complete(),new Nutrients(nutrient(totals.kcal()),nutrient(totals.proteinG()),nutrient(totals.fatG()),nutrient(totals.carbsG())),origins),JournalOverviewMath.training(perEntry),List.copyOf(sources)));
        }
        return new Snapshot(from,to,identity.timeZone(),hash(List.of(from,to,identity.timeZone(),identity.lifecycleEpoch(),raw)),rows.size(),JournalOverviewMath.aggregate(rows),List.copyOf(rows));
    }
    private Nutrient nutrient(NutritionJournal.Nutrient value){return new Nutrient(value.knownTotal(),value.missingLines());}
    private static String hash(Object value){try{return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(value)));}catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
}
