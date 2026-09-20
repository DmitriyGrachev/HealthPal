package com.fit.fitnessapp.workout.adapter.out.persistence;

import com.fit.fitnessapp.workout.WorkoutDraft;
import com.fit.fitnessapp.workout.WorkoutJournal.Receipt;
import com.fit.fitnessapp.workout.application.port.out.WorkoutJournalRepository;
import com.fit.fitnessapp.workout.domain.WorkoutJournalFailure;
import com.fit.fitnessapp.workout.domain.WorkoutJournalJson;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Component
public class WorkoutJournalJdbcAdapter implements WorkoutJournalRepository {
    private final JdbcTemplate jdbc;
    public WorkoutJournalJdbcAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public boolean lockOwner(Long owner, UUID epoch) {
        return epoch != null && jdbc.query("SELECT lifecycle_epoch FROM users WHERE id=? FOR UPDATE",
                (rs, row) -> rs.getObject(1, UUID.class), owner).stream().anyMatch(epoch::equals);
    }

    @Override public List<Content> contents(Long owner, LocalDate from, LocalDate to) {
        List<Content> result = new ArrayList<>(jdbc.query("""
                SELECT * FROM workout_journal_entry WHERE user_id=? AND NOT deleted
                  AND entry_date BETWEEN ? AND ? ORDER BY entry_date,id LIMIT 2001
                """, (rs, row) -> nativeContent(rs), owner, from, to));
        var strength = jdbc.queryForList("""
                SELECT id,date::date AS journal_day FROM workout WHERE user_id=?
                  AND date::date BETWEEN ? AND ? ORDER BY date,id LIMIT 2001
                """, owner, from, to);
        if (result.size() + strength.size() > 2000) throw new WorkoutJournalFailure("PERIOD_TOO_LARGE");
        for (var row : strength) result.add(strength(owner, ((Number) row.get("id")).longValue(), ((java.sql.Date) row.get("journal_day")).toLocalDate()));
        result.addAll(jdbc.query("""
                SELECT *,date::date AS journal_day FROM workout_cardio WHERE user_id=?
                  AND date::date BETWEEN ? AND ? ORDER BY date,id LIMIT 2001
                """, (rs, row) -> cardio(rs), owner, from, to));
        if (result.size() > 2000) throw new WorkoutJournalFailure("PERIOD_TOO_LARGE");
        return result.stream().sorted(Comparator.comparing((Content c) -> c.draft().date()).thenComparing(Content::key)).toList();
    }

    @Override public Optional<Content> content(Long owner, String key) {
        if (key == null || key.length() > 96) return Optional.empty();
        try {
            if (key.startsWith("NATIVE:")) return jdbc.query("SELECT * FROM workout_journal_entry WHERE user_id=? AND id=?",
                    (rs, row) -> nativeContent(rs), owner, UUID.fromString(key.substring(7))).stream().findFirst();
            if (key.startsWith("JEFIT_WORKOUT:")) {
                long id = Long.parseLong(key.substring(14));
                return jdbc.query("SELECT date::date FROM workout WHERE user_id=? AND id=?", (rs, row) -> rs.getDate(1).toLocalDate(), owner, id)
                        .stream().findFirst().map(date -> strength(owner, id, date));
            }
            if (key.startsWith("JEFIT_CARDIO:")) return jdbc.query("SELECT *,date::date AS journal_day FROM workout_cardio WHERE user_id=? AND id=?",
                    (rs, row) -> cardio(rs), owner, Long.parseLong(key.substring(13))).stream().findFirst();
        } catch (IllegalArgumentException ignored) { return Optional.empty(); }
        return Optional.empty();
    }

    private Content nativeContent(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Content("NATIVE:" + rs.getObject("id"), "HEALTHPAL", rs.getLong("version"), rs.getBoolean("deleted"),
                WorkoutJournalJson.read(rs.getString("payload"), WorkoutDraft.class), null);
    }
    private Content strength(Long owner, long id, LocalDate date) {
        var exercises = jdbc.query("""
                SELECT e.id,e.exercise_name FROM workout_exercises e JOIN workout w ON w.id=e.workout_id
                WHERE w.user_id=? AND w.id=? ORDER BY e.jefit_log_id NULLS FIRST,e.id
                """, (rs, row) -> new WorkoutDraft.Exercise(rs.getString("exercise_name"), jdbc.query("""
                    SELECT reps,weight FROM workout_sets WHERE exercise_id=? ORDER BY set_index,weight,reps,id
                    """, (set, n) -> new WorkoutDraft.StrengthSet(set.getInt("reps"), set.getBigDecimal("weight")), rs.getLong("id"))), owner, id);
        return new Content("JEFIT_WORKOUT:" + id, "JEFIT", 0, false,
                new WorkoutDraft(date, "Тренировка из Jefit", null, exercises, List.of()), null);
    }
    private Content cardio(java.sql.ResultSet rs) throws java.sql.SQLException {
        String name = rs.getString("exercise_name");
        var item = new WorkoutDraft.Cardio(name == null || name.isBlank() ? "Кардио" : name,
                rs.getInt("duration_seconds"), rs.getBigDecimal("distance"), "SOURCE");
        return new Content("JEFIT_CARDIO:" + rs.getLong("id"), "JEFIT", 0, false,
                new WorkoutDraft(rs.getDate("journal_day").toLocalDate(), "Кардио из Jefit", null, List.of(), List.of(item)), rs.getBigDecimal("calories"));
    }

    @Override public Selection selection(Long owner, String key) {
        return jdbc.query("SELECT version,counted,duplicate_of FROM workout_journal_selection WHERE user_id=? AND entry_key=?",
                (rs, row) -> new Selection(rs.getLong(1), rs.getBoolean(2), rs.getString(3)), owner, key)
                .stream().findFirst().orElseGet(Selection::initial);
    }
    @Override public void saveNative(Long owner, Content content) {
        if (!content.key().startsWith("NATIVE:")) throw new WorkoutJournalFailure("READ_ONLY_SOURCE");
        jdbc.update("""
                INSERT INTO workout_journal_entry(id,user_id,entry_date,version,deleted,payload)
                VALUES(?,?,?,?,?,?::jsonb) ON CONFLICT(id) DO UPDATE SET entry_date=EXCLUDED.entry_date,
                version=EXCLUDED.version,deleted=EXCLUDED.deleted,payload=EXCLUDED.payload,updated_at=now()
                WHERE workout_journal_entry.user_id=EXCLUDED.user_id
                """, UUID.fromString(content.key().substring(7)), owner, content.draft().date(), content.version(),
                content.deleted(), WorkoutJournalJson.write(content.draft()));
    }
    @Override public void saveSelection(Long owner, String key, Selection selection) {
        jdbc.update("""
                INSERT INTO workout_journal_selection(user_id,entry_key,version,counted,duplicate_of)
                VALUES(?,?,?,?,?) ON CONFLICT(user_id,entry_key) DO UPDATE SET version=EXCLUDED.version,
                counted=EXCLUDED.counted,duplicate_of=EXCLUDED.duplicate_of,updated_at=now()
                """, owner, key, selection.version(), selection.counted(), selection.duplicateOf());
    }
    @Override public Optional<StoredOperation> operation(Long owner, UUID id) {
        return jdbc.query("SELECT fingerprint,before_state,receipt FROM workout_journal_operation WHERE user_id=? AND command_id=?",
                (rs, row) -> new StoredOperation(rs.getString(1), rs.getString(2) == null ? null : WorkoutJournalJson.read(rs.getString(2), State.class),
                        WorkoutJournalJson.read(rs.getString(3), Receipt.class)), owner, id).stream().findFirst();
    }
    @Override public void record(Long owner, String hash, State before, Receipt receipt) {
        jdbc.update("""
                INSERT INTO workout_journal_operation(user_id,command_id,fingerprint,target_key,before_state,receipt)
                VALUES(?,?,?,?,?::jsonb,?::jsonb)
                """, owner, receipt.commandId(), hash, receipt.targetKey(), before == null ? null : WorkoutJournalJson.write(before), WorkoutJournalJson.write(receipt));
    }
}
