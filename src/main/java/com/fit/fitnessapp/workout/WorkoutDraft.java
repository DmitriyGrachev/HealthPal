package com.fit.fitnessapp.workout;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Typed content shared by the journal form and conversational commands. */
public record WorkoutDraft(LocalDate date, String title, String note,
                           List<Exercise> exercises, List<Cardio> cardio) {
    @com.fasterxml.jackson.annotation.JsonAnySetter public void unknown(String name, Object value) { invalid(); }
    public record Exercise(String name, List<StrengthSet> sets) {
        @com.fasterxml.jackson.annotation.JsonAnySetter public void unknown(String name, Object value) { invalid(); }
    }
    public record StrengthSet(int reps, BigDecimal weightKg) {
        public StrengthSet { weightKg = number(weightKg); }
        @com.fasterxml.jackson.annotation.JsonAnySetter public void unknown(String name, Object value) { invalid(); }
    }
    public record Cardio(String name, int durationSeconds, BigDecimal distance, String distanceUnit) {
        public Cardio { distance = number(distance); }
        @com.fasterxml.jackson.annotation.JsonAnySetter public void unknown(String name, Object value) { invalid(); }
    }
    private static BigDecimal number(BigDecimal value) {
        return value == null ? null : new BigDecimal(value.stripTrailingZeros().toPlainString());
    }

    public void validate() {
        if (date == null || date.isBefore(LocalDate.of(1900, 1, 1))) invalid();
        text(title, 160);
        if (note != null && note.length() > 2000) invalid();
        if (exercises == null || cardio == null || exercises.size() > 50 || cardio.size() > 20
                || exercises.isEmpty() && cardio.isEmpty()) invalid();
        for (var exercise : exercises) {
            if (exercise == null) invalid();
            text(exercise.name(), 250);
            if (exercise.sets() == null || exercise.sets().isEmpty() || exercise.sets().size() > 50) invalid();
            for (var set : exercise.sets()) {
                if (set == null || set.reps() < 1 || set.reps() > 1000) invalid();
                quantity(set.weightKg(), "2000");
            }
        }
        for (var item : cardio) {
            if (item == null) invalid();
            text(item.name(), 250);
            if (item.durationSeconds() < 1 || item.durationSeconds() > 86400) invalid();
            quantity(item.distance(), "10000");
            if (item.distance() == null ? item.distanceUnit() != null
                    : !java.util.Set.of("M", "KM", "MILE").contains(item.distanceUnit() == null ? "" : item.distanceUnit())) invalid();
        }
    }
    private static void quantity(BigDecimal value, String maximum) {
        if (value != null && (value.signum() < 0 || value.compareTo(new BigDecimal(maximum)) > 0
                || value.scale() > 3 || value.scale() < -6)) invalid();
    }
    private static void text(String value, int maximum) {
        if (value == null || value.isBlank() || value.length() > maximum) invalid();
    }
    private static void invalid() { throw new IllegalArgumentException("INVALID_WORKOUT"); }
}
