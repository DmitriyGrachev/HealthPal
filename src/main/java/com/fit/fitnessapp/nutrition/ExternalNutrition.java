package com.fit.fitnessapp.nutrition;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.time.*;
import java.util.*;

/** Live provider content. Never persist, publish or use as a saved AI context. */
public final class ExternalNutrition {
    public enum Mode { NATIVE, FATSECRET, MIXED }
    public record Entry(String id, String name, String description, String meal, FoodSpec.Macros macros) {
        @Override public String toString() { return "ExternalNutrition.Entry[transient]"; }
    }
    public record MonthDay(LocalDate date, FoodSpec.Macros macros) {
        @Override public String toString() { return "ExternalNutrition.MonthDay[transient]"; }
    }
    public record Status(boolean enabled, boolean connected, UUID connectionEpoch) {}
    /** Only user decisions, native versions and permitted provider identifiers. */
    public record Selection(LocalDate date, Mode mode, Set<UUID> excludedNativeIds, Set<String> excludedExternalIds,
                            Set<String> seenExternalIds, long nativeVersion, UUID connectionEpoch, long expectedVersion) {
        @JsonAnySetter public void unknown(String name, Object value) { throw new IllegalArgumentException("INVALID_SELECTION"); }
    }
    public record Preference(long version, Selection selection) {}
    public record Totals(NutritionJournal.Nutrient kcal, NutritionJournal.Nutrient proteinG, NutritionJournal.Nutrient fatG,
                         NutritionJournal.Nutrient carbsG, int lineCount, int nativeMeals, int externalEntries) {}
    public record DayView(LocalDate date, UUID connectionEpoch, Instant fetchedAt, String availability,
                          NutritionJournal.Day own, List<Entry> entries, Preference preference, boolean needsReview, Totals totals) {
        @Override public String toString() { return "ExternalNutrition.DayView[transient]"; }
    }
    public record MonthView(YearMonth month, UUID connectionEpoch, Instant fetchedAt, List<MonthDay> days) {
        @Override public String toString() { return "ExternalNutrition.MonthView[transient]"; }
    }
    private ExternalNutrition() {}
}
