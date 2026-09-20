package com.fit.fitnessapp.workout;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

class WorkoutDraftTest {
    private final LocalDate date = LocalDate.of(2026, 9, 19);

    @Test void rejectsInvalidQuantitiesAndUnspecifiedDistanceUnitsButAllowsUnknownAndBodyweight() {
        var valid = new WorkoutDraft(date, "Тренировка", "", List.of(new WorkoutDraft.Exercise("Присед",
                List.of(new WorkoutDraft.StrengthSet(8, BigDecimal.ZERO), new WorkoutDraft.StrengthSet(8, null)))), List.of());
        assertThatCode(valid::validate).doesNotThrowAnyException();
        assertThat(new WorkoutDraft.StrengthSet(8, new BigDecimal("65.00")))
                .isEqualTo(new WorkoutDraft.StrengthSet(8, new BigDecimal("65")));
        for (var invalid : List.of(
                new WorkoutDraft(date, "Пустая", null, List.of(), List.of()),
                new WorkoutDraft(date, "Силовая", null, List.of(new WorkoutDraft.Exercise("Жим",
                        List.of(new WorkoutDraft.StrengthSet(8, new BigDecimal("-1"))))), List.of()),
                new WorkoutDraft(date, "Бег", null, List.of(), List.of(new WorkoutDraft.Cardio("Бег", 1200, new BigDecimal("5"), null))),
                new WorkoutDraft(date, "Бег", null, List.of(), List.of(new WorkoutDraft.Cardio("Бег", -10, null, null))))) {
            assertThatThrownBy(invalid::validate).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
