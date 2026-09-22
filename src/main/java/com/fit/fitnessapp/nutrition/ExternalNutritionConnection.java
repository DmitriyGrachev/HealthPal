package com.fit.fitnessapp.nutrition;
/** Metadata only; no OAuth credentials or diary content. */
public interface ExternalNutritionConnection {
    ExternalNutrition.Status status(Long owner);
}
