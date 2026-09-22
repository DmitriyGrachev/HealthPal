package com.fit.fitnessapp.nutrition;

import java.math.BigDecimal;
import com.fasterxml.jackson.annotation.JsonAnySetter;
public record FoodSpec(String name, BigDecimal basisQuantity, Unit basisUnit, BigDecimal basisWeightGrams,
                       Macros macros, NumberSource numberSource) {
    public enum Unit { G, ML, PIECE, SERVING }
    public enum NumberSource { LABEL, MANUAL, ESTIMATE }
    public FoodSpec { basisQuantity = normalized(basisQuantity); basisWeightGrams = normalized(basisWeightGrams); }
    public record Macros(BigDecimal kcal, BigDecimal proteinG, BigDecimal fatG, BigDecimal carbsG) {
        public Macros { kcal = normalized(kcal); proteinG = normalized(proteinG); fatG = normalized(fatG); carbsG = normalized(carbsG); }
        @JsonAnySetter public void unknown(String key, Object value) { invalid(); }
    }
    @JsonAnySetter public void unknown(String key, Object value) { invalid(); }
    public void validate() {
        text(name, 250); quantity(basisQuantity, false, true); quantity(basisWeightGrams, true, true);
        if (basisUnit == null || macros == null || numberSource == null) invalid();
        quantity(macros.kcal(), true, false); quantity(macros.proteinG(), true, false);
        quantity(macros.fatG(), true, false); quantity(macros.carbsG(), true, false);
    }
    public static BigDecimal normalized(BigDecimal value) { return value == null ? null : new BigDecimal(value.stripTrailingZeros().toPlainString()); }
    public static void quantity(BigDecimal value, boolean nullable, boolean positive) {
        if (value == null) { if (!nullable) invalid(); return; }
        if (value.signum() < 0 || positive && value.signum() == 0 || value.compareTo(new BigDecimal("100000")) > 0 || value.scale() > 3) invalid();
    }
    public static void text(String value, int max) { if (value == null || value.isBlank() || value.length() > max) invalid(); }
    public static void invalid() { throw new IllegalArgumentException("INVALID_NUTRITION"); }
}
