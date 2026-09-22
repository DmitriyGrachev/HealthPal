package com.fit.fitnessapp.nutrition;

import com.fit.fitnessapp.support.AbstractPostgresIntegrationTest;
import com.fit.fitnessapp.nutrition.adapter.out.persistence.NutritionUserDataLifecycleParticipant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static com.fit.fitnessapp.nutrition.NutritionJournal.*;

class NutritionJournalNativeIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired ApplicationContext app;
    @Autowired JdbcTemplate jdbc;
    @Test void foodSnapshotsVersionsReplayAndDisconnectProtectThePersonalDiary() {
        var journal = app.getBeanProvider(NutritionJournal.class).getIfAvailable();
        assertThat(journal).as("Personal nutrition journal is available").isNotNull();
        long owner = user("food"), other = user("food-other");
        try {
            UUID epoch = jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?", UUID.class, owner);
            LocalDate first = LocalDate.of(2026, 9, 18), second = first.plusDays(1);
            var food = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.CREATE_FOOD, null, null, null, spec("65"), null, null, null));
            var snapshot = journal.foods(owner, "Йогурт").getFirst().spec();
            var draft = meal(first, snapshot, "150");
            var create = new Command(UUID.randomUUID(), Action.CREATE_MEAL, null, null, draft, null, null, null, null);
            var saved = journal.execute(owner, epoch, create);
            assertThat(journal.execute(owner, epoch, create)).isEqualTo(saved);
            assertThat(journal.day(owner, first).totals().kcal().knownTotal()).isEqualByComparingTo("97.5");
            assertThat(journal.day(owner, first).totals().proteinG().missingLines()).isOne();
            assertThat(journal.meals(other, first, second)).isEmpty();
            assertThatThrownBy(() -> journal.meal(other, saved.targetId())).hasMessageContaining("NOT_FOUND");
            assertThatThrownBy(() -> journal.execute(owner, UUID.randomUUID(), create)).hasMessageContaining("NOT_FOUND");
            journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UPDATE_FOOD, food.targetId(), food.afterVersion(), null, spec("100"), null, null, null));
            assertThat(journal.day(owner, first).totals().kcal().knownTotal()).isEqualByComparingTo("97.5");
            var moved = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UPDATE_MEAL, saved.targetId(), saved.afterVersion(), meal(second, snapshot, "200"), null, null, null, null));
            assertThat(journal.day(owner, first).meals()).isEmpty();
            assertThat(journal.day(owner, second).totals().kcal().knownTotal()).isEqualByComparingTo("130");
            assertThat(journal.sources(owner, first, second)).filteredOn(s -> s.date().equals(first)).singleElement().satisfies(s -> assertThat(s.present()).isFalse());
            assertThatThrownBy(() -> journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.DELETE_MEAL, saved.targetId(), saved.afterVersion(), null, null, null, null, null))).hasMessageContaining("VERSION_CONFLICT");
            journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.UNDO, null, null, null, null, null, null, moved.commandId()));
            var complete = journal.execute(owner, epoch, new Command(UUID.randomUUID(), Action.SET_COMPLETE, null, journal.day(owner, first).version(), null, null, first, true, null));
            assertThat(journal.day(owner, first).complete()).isTrue();
            var participant = app.getBean(NutritionUserDataLifecycleParticipant.class);
            var tx = new TransactionTemplate(app.getBean(PlatformTransactionManager.class));
            tx.executeWithoutResult(s -> participant.disconnectExternalAccount(owner));
            assertThat(journal.day(owner, first).totals().kcal().knownTotal()).isEqualByComparingTo("97.5");
            assertThat(journal.receipt(owner, complete.commandId())).isPresent();
            assertThat(participant.exportData(owner).values()).containsKeys("journalMeals", "journalFoods", "journalDays", "journalCommands", "journalImports");
            tx.executeWithoutResult(s -> participant.deleteData(owner));
            assertThat(journal.day(owner, first).meals()).isEmpty();
            assertThat(journal.foods(owner, "")).isEmpty();
            assertThat(journal.receipt(owner, saved.commandId())).isEmpty();
        } finally { jdbc.update("DELETE FROM users WHERE id IN (?,?)", owner, other); }
    }
    private long user(String name) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES(?,?,?) RETURNING id", Long.class, name + suffix, name + suffix + "@example.invalid", "unused");
    }
    static FoodSpec spec(String kcal) { return new FoodSpec("Йогурт", new BigDecimal("100"), FoodSpec.Unit.G, null, new FoodSpec.Macros(new BigDecimal(kcal), null, BigDecimal.ZERO, BigDecimal.ZERO), FoodSpec.NumberSource.LABEL); }
    static MealDraft meal(LocalDate date, FoodSpec food, String quantity) { return new MealDraft(date, "Завтрак", null, List.of(new MealDraft.Line(food, new BigDecimal(quantity), FoodSpec.Unit.G, null))); }
}
