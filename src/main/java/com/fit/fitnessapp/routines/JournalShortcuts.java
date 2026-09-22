package com.fit.fitnessapp.routines;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fit.fitnessapp.nutrition.MealDraft;
import com.fit.fitnessapp.nutrition.NutritionJournal;
import com.fit.fitnessapp.workout.WorkoutDraft;
import com.fit.fitnessapp.workout.WorkoutJournal;
import java.time.LocalDate;
import java.util.*;

public interface JournalShortcuts {
    record MealPattern(String title, String note, List<MealDraft.Line> lines) {
        @JsonAnySetter public void unknown(String key,Object value){throw new IllegalArgumentException("INVALID_TEMPLATE");}
        public MealDraft on(LocalDate date) { return new MealDraft(date,title,note,lines); }
    }
    record WorkoutPattern(String title,String note,List<WorkoutDraft.Exercise> exercises,List<WorkoutDraft.Cardio> cardio) {
        @JsonAnySetter public void unknown(String key,Object value){throw new IllegalArgumentException("INVALID_TEMPLATE");}
        public WorkoutDraft on(LocalDate date){return new WorkoutDraft(date,title,note,exercises,cardio);}
    }
    record Template(UUID id,long version,String name,MealPattern meal,WorkoutPattern workout) {}
    record Draft(MealDraft meal,WorkoutDraft workout) {}
    record Food(NutritionJournal.Food food,boolean favorite) {}
    record Recent(List<NutritionJournal.Meal> meals,List<WorkoutJournal.Entry> workouts,LocalDate fromDate,LocalDate toDate) {}
    enum Action { SAVE_TEMPLATE, DELETE_TEMPLATE, SET_FAVORITE }
    record Command(UUID commandId,Action action,UUID targetId,Long expectedVersion,String name,
                   MealPattern meal,WorkoutPattern workout,UUID foodId,Boolean favorite) {
        @JsonAnySetter public void unknown(String key,Object value){throw new IllegalArgumentException("INVALID_TEMPLATE");}
    }
    record Receipt(UUID commandId,UUID targetId,long version) {}
    List<Template> templates(Long owner);
    Draft draft(Long owner,UUID id);
    List<Food> foods(Long owner);
    Recent recent(Long owner);
    Receipt execute(Long owner,UUID epoch,Command command);
}
