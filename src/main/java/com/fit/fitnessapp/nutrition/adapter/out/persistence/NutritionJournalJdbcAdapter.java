package com.fit.fitnessapp.nutrition.adapter.out.persistence;

import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.nutrition.application.port.out.NutritionJournalRepository;
import com.fit.fitnessapp.nutrition.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.*;
import java.util.*;

@Component
public class NutritionJournalJdbcAdapter implements NutritionJournalRepository {
    private final JdbcTemplate jdbc;
    public NutritionJournalJdbcAdapter(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public boolean lockOwner(Long owner, UUID epoch) {
        return epoch != null && jdbc.query("SELECT lifecycle_epoch FROM users WHERE id=? FOR UPDATE", (rs, n) -> rs.getObject(1, UUID.class), owner).stream().anyMatch(epoch::equals);
    }
    private MealState mealRow(ResultSet rs, int n) throws SQLException {
        return new MealState(rs.getObject("id", UUID.class), rs.getLong("version"), rs.getBoolean("deleted"), rs.getString("origin"),
                rs.getObject("import_id", UUID.class), rs.getString("external_id"), NutritionJournalJson.read(rs.getString("payload"), MealDraft.class));
    }
    @Override public Optional<MealState> meal(Long owner, UUID id) {
        return jdbc.query("SELECT * FROM nutrition_journal_meal WHERE user_id=? AND id=?", this::mealRow, owner, id).stream().findFirst();
    }
    @Override public Optional<MealState> externalMeal(Long owner, String externalId) {
        return jdbc.query("SELECT * FROM nutrition_journal_meal WHERE user_id=? AND external_id=?", this::mealRow, owner, externalId).stream().findFirst();
    }
    @Override public List<MealState> meals(Long owner, LocalDate from, LocalDate to) {
        var result = jdbc.query("SELECT * FROM nutrition_journal_meal WHERE user_id=? AND NOT deleted AND meal_date BETWEEN ? AND ? ORDER BY meal_date,created_at,id LIMIT 2001", this::mealRow, owner, from, to);
        if (result.size() > 2000) throw new NutritionJournalFailure("PERIOD_TOO_LARGE");
        return result;
    }
    @Override public List<MealState> importedMeals(Long owner, UUID importId) {
        return jdbc.query("SELECT * FROM nutrition_journal_meal WHERE user_id=? AND import_id=? AND NOT deleted ORDER BY id", this::mealRow, owner, importId);
    }
    @Override public void saveMeal(Long owner, MealState state) {
        int count = jdbc.update("""
                INSERT INTO nutrition_journal_meal(id,user_id,meal_date,version,deleted,origin,import_id,external_id,payload)
                VALUES(?,?,?,?,?,?,?,?,?::jsonb) ON CONFLICT(id) DO UPDATE SET meal_date=EXCLUDED.meal_date,
                version=EXCLUDED.version,deleted=EXCLUDED.deleted,import_id=EXCLUDED.import_id,payload=EXCLUDED.payload,updated_at=now()
                WHERE nutrition_journal_meal.user_id=EXCLUDED.user_id
                """, state.id(), owner, state.draft().date(), state.version(), state.deleted(), state.origin(), state.importId(), state.externalId(), NutritionJournalJson.write(state.draft()));
        if (count != 1) throw new NutritionJournalFailure("NOT_FOUND");
    }
    private FoodState foodRow(ResultSet rs, int n) throws SQLException {
        return new FoodState(rs.getObject("id", UUID.class), rs.getLong("version"), rs.getBoolean("deleted"), NutritionJournalJson.read(rs.getString("payload"), FoodSpec.class));
    }
    @Override public Optional<FoodState> food(Long owner, UUID id) { return jdbc.query("SELECT * FROM nutrition_journal_food WHERE user_id=? AND id=?", this::foodRow, owner, id).stream().findFirst(); }
    @Override public List<FoodState> foods(Long owner, String search) {
        return jdbc.query("SELECT * FROM nutrition_journal_food WHERE user_id=? AND NOT deleted AND position(lower(?) in lower(payload->>'name'))>0 ORDER BY updated_at DESC,id LIMIT 50", this::foodRow, owner, search);
    }
    @Override public void saveFood(Long owner, FoodState state) {
        int count = jdbc.update("""
                INSERT INTO nutrition_journal_food(id,user_id,version,deleted,payload) VALUES(?,?,?,?,?::jsonb)
                ON CONFLICT(id) DO UPDATE SET version=EXCLUDED.version,deleted=EXCLUDED.deleted,payload=EXCLUDED.payload,updated_at=now()
                WHERE nutrition_journal_food.user_id=EXCLUDED.user_id
                """, state.id(), owner, state.version(), state.deleted(), NutritionJournalJson.write(state.spec()));
        if (count != 1) throw new NutritionJournalFailure("NOT_FOUND");
    }
    private DayState dayRow(ResultSet rs, int n) throws SQLException {
        return new DayState(rs.getDate("day_date").toLocalDate(), rs.getLong("version"), rs.getBoolean("complete"), rs.getBoolean("present"),
                rs.getString("content_hash"), rs.getObject("lifecycle_epoch", UUID.class), rs.getTimestamp("updated_at").toInstant());
    }
    @Override public DayState day(Long owner, LocalDate date) {
        return jdbc.query("SELECT * FROM nutrition_journal_day WHERE user_id=? AND day_date=?", this::dayRow, owner, date)
                .stream().findFirst().orElseGet(() -> new DayState(date, 0, false, false, null, null, null));
    }
    @Override public List<DayState> days(Long owner, LocalDate from, LocalDate to) {
        return jdbc.query("SELECT * FROM nutrition_journal_day WHERE user_id=? AND day_date BETWEEN ? AND ? ORDER BY day_date", this::dayRow, owner, from, to);
    }
    @Override public void saveDay(Long owner, DayState state) {
        jdbc.update("""
                INSERT INTO nutrition_journal_day(user_id,day_date,version,complete,present,content_hash,lifecycle_epoch,updated_at)
                VALUES(?,?,?,?,?,?,?,?) ON CONFLICT(user_id,day_date) DO UPDATE SET version=EXCLUDED.version,
                complete=EXCLUDED.complete,present=EXCLUDED.present,content_hash=EXCLUDED.content_hash,lifecycle_epoch=EXCLUDED.lifecycle_epoch,updated_at=EXCLUDED.updated_at
                """, owner, state.date(), state.version(), state.complete(), state.present(), state.hash(), state.epoch(), java.sql.Timestamp.from(state.updatedAt()));
    }
    @Override public Optional<Operation> operation(Long owner, UUID commandId) {
        return jdbc.query("SELECT fingerprint,before_state,receipt FROM nutrition_journal_command WHERE user_id=? AND command_id=?", (rs, n) ->
                new Operation(rs.getString(1), rs.getString(2) == null ? null : NutritionJournalJson.read(rs.getString(2), Before.class),
                        NutritionJournalJson.read(rs.getString(3), NutritionJournal.Receipt.class)), owner, commandId).stream().findFirst();
    }
    @Override public void record(Long owner, String fingerprint, Before before, NutritionJournal.Receipt receipt) {
        jdbc.update("INSERT INTO nutrition_journal_command(user_id,command_id,fingerprint,before_state,receipt) VALUES(?,?,?,?::jsonb,?::jsonb)",
                owner, receipt.commandId(), fingerprint, before == null ? null : NutritionJournalJson.write(before), NutritionJournalJson.write(receipt));
    }
    @Override public List<ImportState> imports(Long owner) {
        return jdbc.query("SELECT * FROM nutrition_journal_import WHERE user_id=? ORDER BY created_at,id", (rs, n) ->
                new ImportState(rs.getObject("id", UUID.class), rs.getString("file_hash"), rs.getLong("version"), rs.getBoolean("active"), rs.getBoolean("identified"), rs.getInt("row_count"), rs.getTimestamp("created_at").toInstant()), owner);
    }
    @Override public void saveImport(Long owner, ImportState state) {
        int count = jdbc.update("""
                INSERT INTO nutrition_journal_import(id,user_id,file_hash,version,active,identified,row_count,created_at) VALUES(?,?,?,?,?,?,?,?)
                ON CONFLICT(id) DO UPDATE SET version=EXCLUDED.version,active=EXCLUDED.active,row_count=EXCLUDED.row_count
                WHERE nutrition_journal_import.user_id=EXCLUDED.user_id
                """, state.id(), owner, state.fileHash(), state.version(), state.active(), state.identified(), state.rowCount(), java.sql.Timestamp.from(state.createdAt()));
        if (count != 1) throw new NutritionJournalFailure("NOT_FOUND");
    }
}
