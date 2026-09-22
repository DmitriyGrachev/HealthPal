package com.fit.fitnessapp.nutrition;

import com.fit.fitnessapp.nutrition.domain.NutritionJournalMath;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class NutritionJournalMathTest {
    @ParameterizedTest @CsvSource({"150,G,,97.500", "2,PIECE,40,52.000", "2,PIECE,,", "100,ML,,"})
    void calculatesOnlyExplicitUnitsAndKeepsUnknownNutrients(String amount, FoodSpec.Unit unit, String grams, String expected) {
        var food = food();
        var result = NutritionJournalMath.line(new MealDraft.Line(food, new BigDecimal(amount), unit, grams == null ? null : new BigDecimal(grams)));
        if (expected == null) assertThat(result.kcal()).isNull(); else assertThat(result.kcal()).isEqualByComparingTo(expected);
        assertThat(result.proteinG()).isNull();
    }
    @Test void rejectsNegativeAmountsAndKeepsLabelCaloriesIndependentOfMacros() {
        var line = new MealDraft.Line(food(), new BigDecimal("-1"), FoodSpec.Unit.G, null);
        assertThatThrownBy(() -> new MealDraft(LocalDate.of(2026, 9, 18), "Завтрак", null, List.of(line)).validate()).isInstanceOf(IllegalArgumentException.class);
        assertThat(NutritionJournalMath.line(new MealDraft.Line(food(), new BigDecimal("100"), FoodSpec.Unit.G, null)).kcal()).isEqualByComparingTo("65");
    }
    private FoodSpec food() {
        return new FoodSpec("Йогурт", new BigDecimal("100"), FoodSpec.Unit.G, null,
                new FoodSpec.Macros(new BigDecimal("65"), null, BigDecimal.ZERO, BigDecimal.ZERO), FoodSpec.NumberSource.LABEL);
    }
}
