package com.fit.fitnessapp.workout;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Owner-scoped journal boundary; callers supply the authenticated lifecycle epoch. */
@org.springframework.modulith.NamedInterface("journal")
public interface WorkoutJournal {
    enum Action { CREATE, UPDATE, DELETE, SET_COUNTED, UNDO }
    record Command(UUID commandId, Action action, String targetKey, String expectedRevision,
                   WorkoutDraft draft, Boolean counted, String duplicateOf, UUID undoCommandId) {
        @JsonAnySetter public void unknown(String name, Object value) { throw new IllegalArgumentException("Unknown field"); }
    }
    record Receipt(UUID commandId, Action action, String targetKey, String afterRevision,
                   Instant appliedAt, boolean undoable) {}
    record Entry(String key, String origin, boolean editable, String revision, long contentVersion,
                 WorkoutDraft draft, boolean counted, String duplicateOf, BigDecimal reportedCalories) {}
    record Day(LocalDate date, List<Entry> entries, int countedSessions, int sets,
               BigDecimal knownVolumeKg, int unknownWeightSets, long cardioDurationSeconds) {}

    Receipt execute(Long owner, UUID epoch, Command command);
    Optional<Receipt> receipt(Long owner, UUID commandId);
    List<Entry> list(Long owner, LocalDate from, LocalDate to);
    /** Bounded legacy history: throws rather than silently truncating more than 2000 entries. */
    List<Entry> history(Long owner);
    Day day(Long owner, LocalDate date);
}
