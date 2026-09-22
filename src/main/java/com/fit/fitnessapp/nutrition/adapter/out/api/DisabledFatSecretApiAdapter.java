package com.fit.fitnessapp.nutrition.adapter.out.api;

import com.fit.fitnessapp.exception.FeatureDisabledException;
import com.fit.fitnessapp.nutrition.application.port.out.FatSecretApiPort;
import com.fit.fitnessapp.nutrition.domain.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.util.List;
import java.util.Set;

@Component
@ConditionalOnProperty(name = "fatsecret.enabled", havingValue = "false")
public class DisabledFatSecretApiAdapter implements FatSecretApiPort, com.fit.fitnessapp.nutrition.application.port.out.ExternalNutritionProvider {
    public List<com.fit.fitnessapp.nutrition.ExternalNutrition.Entry> readDay(FatSecretToken token, java.time.LocalDate date) { throw disabled(); }
    public List<com.fit.fitnessapp.nutrition.ExternalNutrition.MonthDay> readMonth(FatSecretToken token, java.time.YearMonth month) { throw disabled(); }
    public String getAuthUrl(Long userId) { throw disabled(); }
    public FatSecretAuthResult exchangeToken(String token, String verifier) { throw disabled(); }
    public NutritionDay fetchAndParseFoodEntries(FatSecretToken token, Long userId, long day) { throw disabled(); }
    public NutritionMonthFetchResult fetchAndParseFoodEntriesForCurrentMonth(FatSecretToken token, Long userId, long day) { throw disabled(); }
    public Set<ProviderDataIdentifier> fetchProviderIdentifiersForDay(FatSecretToken token, long day) { throw disabled(); }
    public WeightEntryDto getLatestWeight(FatSecretToken token) { throw disabled(); }
    public List<WeightEntryDto> getWeightHistory(FatSecretToken token, long day) { throw disabled(); }
    public boolean updateWeight(FatSecretToken token, WeightEntryDto entry) { throw disabled(); }
    public List<FatSecretExerciseDto> getExercises(FatSecretToken token) { throw disabled(); }
    public List<FatSecretExerciseEntryDto> getExerciseEntries(FatSecretToken token, long day) { throw disabled(); }
    private FeatureDisabledException disabled() { return new FeatureDisabledException("FATSECRET"); }
}
