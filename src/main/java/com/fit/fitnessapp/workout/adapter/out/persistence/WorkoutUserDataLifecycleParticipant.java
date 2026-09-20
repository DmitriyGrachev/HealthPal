package com.fit.fitnessapp.workout.adapter.out.persistence;

import com.fit.fitnessapp.api.lifecycle.DataRetentionDisclosure;
import com.fit.fitnessapp.api.lifecycle.UserDataExportFragment;
import com.fit.fitnessapp.api.lifecycle.UserDataLifecycleParticipant;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.List;

@Component
@RequiredArgsConstructor
public class WorkoutUserDataLifecycleParticipant implements UserDataLifecycleParticipant {

    private final JdbcTemplate jdbc;

    @Override
    public String key() {
        return "workout";
    }

    @Override public int exportSchemaVersion() { return 2; }

    @Override
    public UserDataExportFragment exportData(Long userId) {
        var values = new java.util.LinkedHashMap<String, Object>(Map.of(
                "workoutSessions", jdbc.queryForList(
                        "SELECT * FROM workout WHERE user_id = ?", userId),
                "workoutExercises", jdbc.queryForList("""
                        SELECT exercise.*
                          FROM workout_exercises exercise
                          JOIN workout session ON session.id = exercise.workout_id
                         WHERE session.user_id = ?
                        """, userId),
                "workoutSets", jdbc.queryForList("""
                        SELECT workout_set.*
                          FROM workout_sets workout_set
                          JOIN workout_exercises exercise ON exercise.id = workout_set.exercise_id
                          JOIN workout session ON session.id = exercise.workout_id
                         WHERE session.user_id = ?
                        """, userId),
                "workoutCardio", jdbc.queryForList(
                        "SELECT * FROM workout_cardio WHERE user_id = ?", userId),
                "workoutSourceState", jdbc.queryForList("""
                        SELECT source_date AS "sourceDate",
                               source_version AS "sourceVersion",
                               present,
                               created_at AS "createdAt",
                               updated_at AS "updatedAt"
                          FROM workout_source_state
                         WHERE user_id = ?
                         ORDER BY source_date
                        """, userId)));
        values.put("journalEntries", jdbc.queryForList("SELECT id,entry_date,version,deleted,payload::text AS payload,created_at,updated_at FROM workout_journal_entry WHERE user_id=? ORDER BY entry_date,id", userId));
        values.put("journalSelections", jdbc.queryForList("SELECT entry_key,version,counted,duplicate_of,updated_at FROM workout_journal_selection WHERE user_id=? ORDER BY entry_key", userId));
        values.put("journalOperations", jdbc.queryForList("SELECT command_id,target_key,before_state::text AS before_state,receipt::text AS receipt,created_at FROM workout_journal_operation WHERE user_id=? ORDER BY created_at,command_id", userId));
        return new UserDataExportFragment(key(), values);
    }

    @Override
    public List<DataRetentionDisclosure> retentionDisclosure() {
        return List.of(new DataRetentionDisclosure(
                "workout",
                DataRetentionDisclosure.StorageClass.LOCAL_CANONICAL,
                DataRetentionDisclosure.RetentionClass.ACCOUNT_LIFETIME,
                null,
                List.of(DataRetentionDisclosure.ExternalProcessor.AI_PROVIDER),
                DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED,
                DataRetentionDisclosure.BackupLimitation.SUBJECT_TO_BACKUP_RETENTION),
                new DataRetentionDisclosure(
                        "workout_source_state",
                        DataRetentionDisclosure.StorageClass.LOCAL_DERIVED,
                        DataRetentionDisclosure.RetentionClass.ACCOUNT_LIFETIME,
                        null,
                        List.of(),
                        DataRetentionDisclosure.DeletionScope.LOCAL_PRIMARY_AND_DERIVED,
                        DataRetentionDisclosure.BackupLimitation.SUBJECT_TO_BACKUP_RETENTION));
    }

    @Override
    public void deleteData(Long userId) {
        jdbc.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, userId);
        jdbc.update("DELETE FROM workout_journal_operation WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM workout_journal_selection WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM workout_journal_entry WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM workout_source_state WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM workout_cardio WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM workout WHERE user_id = ?", userId);
    }
}
