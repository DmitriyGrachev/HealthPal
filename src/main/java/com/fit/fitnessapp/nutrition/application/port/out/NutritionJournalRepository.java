package com.fit.fitnessapp.nutrition.application.port.out;
import com.fit.fitnessapp.nutrition.*;
import java.time.*;
import java.util.*;
public interface NutritionJournalRepository {
    record MealState(UUID id, long version, boolean deleted, String origin, UUID importId, String externalId, MealDraft draft) {}
    record FoodState(UUID id, long version, boolean deleted, FoodSpec spec) {}
    record DayState(LocalDate date, long version, boolean complete, boolean present, String hash, UUID epoch, Instant updatedAt) {}
    record Before(MealState meal, FoodState food, DayState day) {}
    record Operation(String fingerprint, Before before, NutritionJournal.Receipt receipt) {}
    record ImportState(UUID id, String fileHash, long version, boolean active, boolean identified, int rowCount, Instant createdAt) {}
    boolean lockOwner(Long owner, UUID epoch);
    Optional<MealState> meal(Long owner, UUID id);
    Optional<MealState> externalMeal(Long owner, String externalId);
    List<MealState> meals(Long owner, LocalDate from, LocalDate to);
    List<MealState> importedMeals(Long owner, UUID importId);
    void saveMeal(Long owner, MealState state);
    Optional<FoodState> food(Long owner, UUID id);
    List<FoodState> foods(Long owner, String search);
    void saveFood(Long owner, FoodState state);
    DayState day(Long owner, LocalDate date);
    List<DayState> days(Long owner, LocalDate from, LocalDate to);
    void saveDay(Long owner, DayState state);
    Optional<Operation> operation(Long owner, UUID commandId);
    void record(Long owner, String fingerprint, Before before, NutritionJournal.Receipt receipt);
    List<ImportState> imports(Long owner);
    void saveImport(Long owner, ImportState state);
}
