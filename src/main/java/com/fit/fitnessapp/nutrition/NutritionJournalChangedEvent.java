package com.fit.fitnessapp.nutrition;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
/** Metadata of personal food only. Kept separate from restricted provider nutrition. */
public record NutritionJournalChangedEvent(Long owner, UUID lifecycleEpoch, LocalDate date,
                                          long version, boolean present, String hash, Instant occurredAt) {}
