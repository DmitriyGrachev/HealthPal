package com.fit.fitnessapp.nutrition.application.port.out;
import com.fit.fitnessapp.nutrition.ExternalNutrition.*;
import com.fit.fitnessapp.nutrition.domain.FatSecretAuthResult;
import java.time.LocalDate;
import java.util.UUID;
public interface ExternalNutritionState {
    UUID begin(Long owner,UUID epoch);
    void checkAttempt(Long owner,UUID epoch,UUID generation);
    void complete(Long owner,UUID epoch,UUID generation,FatSecretAuthResult result);
    void disconnect(Long owner,UUID epoch);
    void checkConnection(Long owner,UUID epoch,UUID connection);
    UUID connectionEpoch(Long owner);
    Preference preference(Long owner,LocalDate date);
    Preference save(Long owner,UUID epoch,Selection selection);
}
