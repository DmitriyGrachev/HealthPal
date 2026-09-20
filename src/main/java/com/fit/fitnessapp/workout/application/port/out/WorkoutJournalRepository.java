package com.fit.fitnessapp.workout.application.port.out;

import com.fit.fitnessapp.workout.WorkoutDraft;
import com.fit.fitnessapp.workout.WorkoutJournal.Receipt;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkoutJournalRepository {
    record Content(String key, String origin, long version, boolean deleted, WorkoutDraft draft, BigDecimal reportedCalories) {
        public Content { if (reportedCalories != null) reportedCalories = new BigDecimal(reportedCalories.stripTrailingZeros().toPlainString()); }
    }
    record Selection(long version, boolean counted, String duplicateOf) {
        public static Selection initial() { return new Selection(0, true, null); }
    }
    record State(Content content, Selection selection) {}
    record StoredOperation(String fingerprint, State before, Receipt receipt) {}

    boolean lockOwner(Long owner, UUID epoch);
    List<Content> contents(Long owner, LocalDate from, LocalDate to);
    Optional<Content> content(Long owner, String key);
    Selection selection(Long owner, String key);
    void saveNative(Long owner, Content content);
    void saveSelection(Long owner, String key, Selection selection);
    Optional<StoredOperation> operation(Long owner, UUID commandId);
    void record(Long owner, String fingerprint, State before, Receipt receipt);
}
