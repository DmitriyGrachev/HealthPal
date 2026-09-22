package com.fit.fitnessapp.workout;

import com.fit.fitnessapp.support.AbstractPostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static com.fit.fitnessapp.workout.WorkoutJournal.*;

class WorkoutJournalNativeIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired ApplicationContext app;
    @Autowired JdbcTemplate jdbc;

    @Test void journalCommandsAreAtomicRepeatableOwnerScopedAndUndoChecksTheCurrentRevision() {
        var journal = app.getBeanProvider(WorkoutJournal.class).getIfAvailable();
        assertThat(journal).as("The local workout journal is available").isNotNull();
        long owner = user("journal"), other = user("journal-other");
        try {
            UUID epoch = jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?", UUID.class, owner);
            LocalDate first = LocalDate.of(2026, 9, 18), second = first.plusDays(1);
            var create = new Command(UUID.randomUUID(), Action.CREATE, null, null, draft(first, "60"), null, null, null);
            var receipt = journal.execute(owner, epoch, create);
            assertThat(journal.execute(owner, epoch, create)).isEqualTo(receipt);
            assertThat(journal.day(owner, first).countedSessions()).isOne();
            assertThat(journal.day(owner, first).knownVolumeKg()).isEqualByComparingTo("1440");
            assertThat(app.getBean(WorkoutDailyApi.class).getDailyStats(owner, first).totalVolumeKg()).isEqualTo(1440);
            assertThat(app.getBean(WorkoutWeeklyApi.class).getWeeklyStats(owner, first, second).totalVolumeKg()).isEqualTo(1440);
            assertThat(app.getBean(com.fit.fitnessapp.workout.application.port.in.WorkoutQueryUseCase.class).getAllWorkoutSummaryByUser(owner))
                    .singleElement().satisfies(value -> assertThat(value.getTotalVolume()).isEqualTo(1440));
            assertThat(journal.list(other, first, second)).isEmpty();
            assertThatThrownBy(() -> journal.execute(owner, UUID.randomUUID(), create)).isInstanceOf(RuntimeException.class);
            var update = new Command(UUID.randomUUID(), Action.UPDATE, receipt.targetKey(), receipt.afterRevision(), draft(second, "55"), null, null, null);
            var edited = journal.execute(owner, epoch, update);
            assertThat(journal.day(owner, first).entries()).isEmpty();
            assertThat(journal.day(owner, second).knownVolumeKg()).isEqualByComparingTo("1320");
            assertThat(jdbc.queryForObject("SELECT present FROM workout_source_state WHERE user_id=? AND source_date=?", Boolean.class, owner, first)).isFalse();
            assertThatThrownBy(() -> journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UPDATE,
                    receipt.targetKey(), receipt.afterRevision(), draft(second, "50"), null, null, null))).hasMessageContaining("VERSION_CONFLICT");
            assertThatThrownBy(() -> journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UNDO,
                    null, null, null, null, null, receipt.commandId()))).hasMessageContaining("UNDO_CONFLICT");
            var deleted = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.DELETE,
                    edited.targetKey(), edited.afterRevision(), null, null, null, null));
            assertThat(journal.day(owner, second).entries()).isEmpty();
            journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UNDO, null, null, null, null, null, deleted.commandId()));
            assertThat(journal.day(owner, second).knownVolumeKg()).isEqualByComparingTo("1320");
            var participant = app.getBean(com.fit.fitnessapp.workout.adapter.out.persistence.WorkoutUserDataLifecycleParticipant.class);
            assertThat(participant.exportData(owner).values()).containsKeys("journalEntries", "journalOperations", "journalSelections");
            new org.springframework.transaction.support.TransactionTemplate(app.getBean(org.springframework.transaction.PlatformTransactionManager.class))
                    .executeWithoutResult(s -> participant.deleteData(owner));
            assertThat(journal.list(owner, first, second)).isEmpty();
            assertThat(journal.receipt(owner, receipt.commandId())).isEmpty();
        } finally { jdbc.update("DELETE FROM users WHERE id IN (?,?)", owner, other); }
    }

    @Test void nativeAndJefitEntriesShareTheDayWithoutDuplicatesAndImportCannotOverwriteNative() {
        var journal = app.getBean(WorkoutJournal.class);
        long owner = user("mixed");
        try {
            UUID epoch = jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?", UUID.class, owner);
            LocalDate date = LocalDate.of(2026, 9, 17);
            jdbc.update("UPDATE users SET time_zone='Pacific/Kiritimati' WHERE id=?", owner);
            var nativeReceipt = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.CREATE, null, null, draft(date, "60"), null, null, null));
            var importService = app.getBean(com.fit.fitnessapp.workout.application.service.WorkoutImportCommitService.class);
            var imported = new com.fit.fitnessapp.workout.domain.WorkoutSession(5001L, date.atTime(0, 15),
                    List.of(new com.fit.fitnessapp.workout.domain.Exercise(7001L, "Присед", List.of(new com.fit.fitnessapp.workout.domain.Set(0, 8, 60)))));
            importService.commit(List.of(imported), owner);
            var entries = journal.day(owner, date).entries();
            assertThat(entries).hasSize(2);
            var external = entries.stream().filter(e -> !e.editable()).findFirst().orElseThrow();
            journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.SET_COUNTED, external.key(), external.revision(), null, false, nativeReceipt.targetKey(), null));
            assertThat(journal.day(owner, date).knownVolumeKg()).isEqualByComparingTo("1440");
            assertThat(journal.day(owner, date).countedSessions()).isOne();
            importService.commit(List.of(imported), owner);
            assertThat(journal.day(owner, date).entries()).hasSize(2);
            assertThat(journal.day(owner, date).knownVolumeKg()).isEqualByComparingTo("1440");
            assertThatThrownBy(() -> journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UPDATE, external.key(),
                    journal.day(owner, date).entries().stream().filter(e -> !e.editable()).findFirst().orElseThrow().revision(), draft(date, "100"), null, null, null)))
                    .hasMessageContaining("READ_ONLY_SOURCE");
        } finally { jdbc.update("DELETE FROM users WHERE id=?", owner); }
    }
    @Test void undoRestoresTheOriginalDayAndDuplicateRelationshipAfterMovingAnExcludedEntry() {
        var journal = app.getBean(WorkoutJournal.class);
        long owner = user("move-duplicate");
        try {
            UUID epoch = jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?", UUID.class, owner);
            LocalDate first = LocalDate.of(2026, 9, 18), second = first.plusDays(1);
            var original = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.CREATE, null, null, draft(first, "60"), null, null, null));
            var copy = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.CREATE, null, null, draft(first, "60"), null, null, null));
            var excluded = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.SET_COUNTED, copy.targetKey(), copy.afterRevision(), null, false, original.targetKey(), null));
            var moved = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UPDATE, copy.targetKey(), excluded.afterRevision(), draft(second, "60"), null, null, null));
            journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UNDO, null, null, null, null, null, moved.commandId()));
            assertThat(journal.day(owner, second).entries()).isEmpty();
            assertThat(journal.day(owner, first).knownVolumeKg()).isEqualByComparingTo("1440");
            assertThat(journal.day(owner, first).entries()).filteredOn(e -> e.key().equals(copy.targetKey())).singleElement()
                    .satisfies(e -> { assertThat(e.duplicateOf()).isEqualTo(original.targetKey()); assertThat(e.counted()).isFalse(); });
        } finally { jdbc.update("DELETE FROM users WHERE id=?", owner); }
    }
    private long user(String name) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES(?,?,?) RETURNING id",
                Long.class, name + suffix, name + suffix + "@example.invalid", "unused");
    }
    private WorkoutDraft draft(LocalDate date, String weight) {
        var set = new WorkoutDraft.StrengthSet(8, new BigDecimal(weight));
        return new WorkoutDraft(date, "Силовая", null,
                List.of(new WorkoutDraft.Exercise("Присед", List.of(set, set, set))), List.of());
    }
}
