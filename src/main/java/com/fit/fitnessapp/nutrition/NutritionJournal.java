package com.fit.fitnessapp.nutrition;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

/** Personal, indefinitely storable food snapshots. No FatSecret response content crosses this boundary. */
@org.springframework.modulith.NamedInterface("journal")
public interface NutritionJournal {
    enum Action { CREATE_MEAL, UPDATE_MEAL, DELETE_MEAL, CREATE_FOOD, UPDATE_FOOD, DELETE_FOOD, SET_COMPLETE, UNDO }
    record Command(UUID commandId, Action action, UUID targetId, Long expectedVersion, MealDraft meal,
                   FoodSpec food, LocalDate date, Boolean complete, UUID undoCommandId) {
        @JsonAnySetter public void unknown(String key, Object value) { FoodSpec.invalid(); }
    }
    record Receipt(UUID commandId, String action, UUID targetId, long afterVersion, LocalDate date, boolean undoable) {}
    record Meal(UUID id, long version, String origin, UUID importId, String externalId, MealDraft draft, List<FoodSpec.Macros> lineTotals) {}
    record Food(UUID id, long version, FoodSpec spec) {}
    record Nutrient(BigDecimal knownTotal, int missingLines) {}
    record Totals(Nutrient kcal, Nutrient proteinG, Nutrient fatG, Nutrient carbsG, int lineCount, int mealCount) {}
    record Day(LocalDate date, long version, boolean complete, List<Meal> meals, Totals totals) {}
    record Source(LocalDate date, long version, boolean present, String hash, UUID lifecycleEpoch, Instant updatedAt) {}
    Receipt execute(Long owner, UUID epoch, Command command);
    Optional<Receipt> receipt(Long owner, UUID id);
    Day day(Long owner, LocalDate date);
    List<Meal> meals(Long owner, LocalDate from, LocalDate to);
    Meal meal(Long owner, UUID id);
    List<Food> foods(Long owner, String search);
    Optional<Food> food(Long owner, UUID id);
    List<Source> sources(Long owner, LocalDate from, LocalDate to);
}
