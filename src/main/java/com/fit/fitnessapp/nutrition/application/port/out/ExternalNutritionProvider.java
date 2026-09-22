package com.fit.fitnessapp.nutrition.application.port.out;
import com.fit.fitnessapp.nutrition.ExternalNutrition;
import com.fit.fitnessapp.nutrition.domain.FatSecretToken;
import java.time.*;
import java.util.List;
public interface ExternalNutritionProvider {
    List<ExternalNutrition.Entry> readDay(FatSecretToken token, LocalDate date);
    List<ExternalNutrition.MonthDay> readMonth(FatSecretToken token, YearMonth month);
}
