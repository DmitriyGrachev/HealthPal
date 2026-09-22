package com.fit.fitnessapp.nutrition.domain;
import com.fit.fitnessapp.nutrition.FoodSpec;
import com.fit.fitnessapp.nutrition.MealDraft;
import java.math.BigDecimal;
import java.math.RoundingMode;
public final class NutritionJournalMath {
    private NutritionJournalMath() {}
    public static FoodSpec.Macros line(MealDraft.Line line) {
        line.validate();
        var food = line.food();
        BigDecimal factor;
        if (line.unit() == food.basisUnit()) factor = line.quantity().divide(food.basisQuantity(), 12, RoundingMode.HALF_UP);
        else {
            BigDecimal amountGrams = line.unit() == FoodSpec.Unit.G ? line.quantity()
                    : line.unitWeightGrams() == null ? null : line.quantity().multiply(line.unitWeightGrams());
            BigDecimal basisGrams = food.basisUnit() == FoodSpec.Unit.G ? food.basisQuantity() : food.basisWeightGrams();
            factor = amountGrams == null || basisGrams == null ? null : amountGrams.divide(basisGrams, 12, RoundingMode.HALF_UP);
        }
        return new FoodSpec.Macros(multiply(food.macros().kcal(), factor), multiply(food.macros().proteinG(), factor),
                multiply(food.macros().fatG(), factor), multiply(food.macros().carbsG(), factor));
    }
    private static BigDecimal multiply(BigDecimal value, BigDecimal factor) {
        return value == null || factor == null ? null : value.multiply(factor).setScale(3, RoundingMode.HALF_UP);
    }
}
