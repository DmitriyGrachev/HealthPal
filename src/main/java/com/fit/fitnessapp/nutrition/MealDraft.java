package com.fit.fitnessapp.nutrition;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonAnySetter;
public record MealDraft(LocalDate date, String title, String note, List<Line> lines) {
    public record Line(FoodSpec food, BigDecimal quantity, FoodSpec.Unit unit, BigDecimal unitWeightGrams) {
        public Line { quantity = FoodSpec.normalized(quantity); unitWeightGrams = FoodSpec.normalized(unitWeightGrams); }
        @JsonAnySetter public void unknown(String key, Object value) { FoodSpec.invalid(); }
        public void validate() {
            if (food == null || unit == null) FoodSpec.invalid();
            food.validate(); FoodSpec.quantity(quantity, false, true); FoodSpec.quantity(unitWeightGrams, true, true);
        }
    }
    @JsonAnySetter public void unknown(String key, Object value) { FoodSpec.invalid(); }
    public void validate() {
        if (date == null || date.isBefore(LocalDate.of(1900, 1, 1))) FoodSpec.invalid();
        FoodSpec.text(title, 160);
        if (note != null && note.length() > 2000 || lines == null || lines.isEmpty() || lines.size() > 50) FoodSpec.invalid();
        for (var line : lines) { if (line == null) FoodSpec.invalid(); line.validate(); }
    }
}
