package com.fit.fitnessapp.nutrition.query;
import java.time.LocalDate;
import java.util.Optional;
public interface LegacyProfileQuery {
    Optional<Profile> read(Long owner);
    record Profile(Double heightCm,Double weightKg,LocalDate weightDate,Integer age,String gender,String previousGoal,
            String source,String freshness) {}
}
