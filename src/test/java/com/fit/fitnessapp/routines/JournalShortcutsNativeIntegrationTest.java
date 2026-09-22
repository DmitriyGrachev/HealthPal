package com.fit.fitnessapp.routines;

import com.fit.fitnessapp.support.AbstractPostgresIntegrationTest;
import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.api.lifecycle.UserDataLifecycleParticipant;
import com.fit.fitnessapp.auth.application.port.in.UserDataLifecycleUseCase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.math.BigDecimal;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class JournalShortcutsNativeIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired JournalShortcuts shortcuts;
    @Autowired NutritionJournal nutrition;
    @Autowired JdbcTemplate jdbc;
    @Autowired List<UserDataLifecycleParticipant> participants;
    @Autowired UserDataLifecycleUseCase lifecycle;
    @Test void templateDraftsDoNotWriteHistoryAndSurviveReplayExportAndDeletion() {
        String name="shortcuts-"+UUID.randomUUID();UUID epoch=UUID.randomUUID();
        Long owner=jdbc.queryForObject("INSERT INTO users(username,email,password,lifecycle_epoch,time_zone) VALUES(?,?,'unused',?,'Pacific/Kiritimati') RETURNING id",Long.class,name,name+"@example.invalid",epoch);
        try {
            var spec=new FoodSpec("Йогурт",new BigDecimal("100"),FoodSpec.Unit.G,null,new FoodSpec.Macros(new BigDecimal("65"),null,null,null),FoodSpec.NumberSource.LABEL);
            var pattern=new JournalShortcuts.MealPattern("Завтрак",null,List.of(new MealDraft.Line(spec,new BigDecimal("150"),FoodSpec.Unit.G,null)));
            var command=new JournalShortcuts.Command(UUID.randomUUID(),JournalShortcuts.Action.SAVE_TEMPLATE,null,null,"Обычный завтрак",pattern,null,null,null);
            var saved=shortcuts.execute(owner,epoch,command);
            assertThat(shortcuts.execute(owner,epoch,command)).isEqualTo(saved);
            assertThat(shortcuts.templates(owner)).hasSize(1);
            var draft=shortcuts.draft(owner,saved.targetId()).meal();
            assertThat(draft.date()).isEqualTo(LocalDate.now(ZoneId.of("Pacific/Kiritimati")));
            assertThat(nutrition.day(owner,draft.date()).meals()).isEmpty();
            var logged=nutrition.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.CREATE_MEAL,null,null,draft,null,null,null,null));
            var revised=new JournalShortcuts.MealPattern("Новый завтрак",null,List.of(new MealDraft.Line(spec,new BigDecimal("200"),FoodSpec.Unit.G,null)));
            shortcuts.execute(owner,epoch,new JournalShortcuts.Command(UUID.randomUUID(),JournalShortcuts.Action.SAVE_TEMPLATE,saved.targetId(),saved.version(),"Новый шаблон",revised,null,null,null));
            assertThat(shortcuts.draft(owner,saved.targetId()).meal().lines().getFirst().quantity()).isEqualByComparingTo("200");
            assertThat(nutrition.meal(owner,logged.targetId()).draft().lines().getFirst().quantity()).isEqualByComparingTo("150");
            assertThatThrownBy(()->shortcuts.execute(owner,epoch,new JournalShortcuts.Command(UUID.randomUUID(),JournalShortcuts.Action.DELETE_TEMPLATE,saved.targetId(),saved.version(),null,null,null,null,null))).hasMessageContaining("VERSION_CONFLICT");
            assertThatThrownBy(()->shortcuts.execute(owner,UUID.randomUUID(),command)).hasMessageContaining("NOT_FOUND");
            assertThatThrownBy(()->shortcuts.draft(-1L,saved.targetId())).hasMessageContaining("NOT_FOUND");
            var food=nutrition.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.CREATE_FOOD,null,null,null,spec,null,null,null));
            shortcuts.execute(owner,epoch,new JournalShortcuts.Command(UUID.randomUUID(),JournalShortcuts.Action.SET_FAVORITE,null,null,null,null,null,food.targetId(),true));
            assertThat(shortcuts.foods(owner).getFirst().favorite()).isTrue();
            var exported=participants.stream().filter(p->p.key().equals("routines")).findFirst().orElseThrow().exportData(owner).values();
            assertThat((List<?>)exported.get("journalTemplates")).hasSize(1);
            assertThat((List<?>)exported.get("journalFavorites")).hasSize(1);
            assertThat((List<?>)exported.get("journalShortcutCommands")).hasSize(3);
            lifecycle.deleteAccount(owner);
            for(String table:List.of("journal_template","journal_favorite_food","journal_shortcut_command"))assertThat(jdbc.queryForObject("SELECT count(*) FROM "+table+" WHERE user_id=?",Long.class,owner)).isZero();
        } finally {jdbc.update("DELETE FROM users WHERE id=?",owner);}
    }
}
