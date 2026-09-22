package com.fit.fitnessapp.nutrition.domain;
public class NutritionJournalFailure extends RuntimeException {
    public NutritionJournalFailure(String code) { super(code); }
    public String code() { return getMessage(); }
}
