package com.fit.fitnessapp.analytics;
import com.fit.fitnessapp.api.journal.JournalOverviewQuery;
import com.fit.fitnessapp.experiment.api.*;
import com.fit.fitnessapp.experiment.application.port.in.PersonalQuestionUseCase;
import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.workout.*;
import com.fit.fitnessapp.support.AbstractPostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
class JournalOverviewNativeIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired JournalOverviewQuery overview;@Autowired NutritionJournal food;@Autowired WorkoutJournal workouts;@Autowired PersonalQuestionUseCase questions;@Autowired JdbcTemplate jdbc;
    @Test void selectedPeriodReferencesChangeAfterMovesAndNeverAcceptAnotherOwnersFingerprint(){
        String name="overview-"+UUID.randomUUID();UUID epoch=UUID.randomUUID();
        Long owner=jdbc.queryForObject("INSERT INTO users(username,email,password,lifecycle_epoch,time_zone) VALUES(?,?,'unused',?,'Pacific/Kiritimati') RETURNING id",Long.class,name,name+"@example.invalid",epoch);
        String otherName="other-"+UUID.randomUUID();Long other=jdbc.queryForObject("INSERT INTO users(username,email,password) VALUES(?,?,'unused') RETURNING id",Long.class,otherName,otherName+"@example.invalid");
        var date=LocalDate.of(2026,9,18);
        try {
            var spec=new FoodSpec("Пища",BigDecimal.ONE,FoodSpec.Unit.SERVING,null,new FoodSpec.Macros(new BigDecimal("100"),null,null,null),FoodSpec.NumberSource.MANUAL);
            var meal=new MealDraft(date,"Обед",null,List.of(new MealDraft.Line(spec,BigDecimal.ONE,FoodSpec.Unit.SERVING,null)));
            var receipt=food.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.CREATE_MEAL,null,null,meal,null,null,null,null));
            var draft=new WorkoutDraft(date,"Жим",null,List.of(new WorkoutDraft.Exercise("Жим",List.of(new WorkoutDraft.StrengthSet(8,new BigDecimal("10"))))),List.of());
            var counted=workouts.execute(owner,epoch,new WorkoutJournal.Command(UUID.randomUUID(),WorkoutJournal.Action.CREATE,null,null,draft,null,null,null));
            var duplicate=workouts.execute(owner,epoch,new WorkoutJournal.Command(UUID.randomUUID(),WorkoutJournal.Action.CREATE,null,null,draft,null,null,null));
            workouts.execute(owner,epoch,new WorkoutJournal.Command(UUID.randomUUID(),WorkoutJournal.Action.SET_COUNTED,duplicate.targetKey(),duplicate.afterRevision(),null,false,counted.targetKey(),null));
            var snapshot=overview.read(owner,date,date.plusDays(1));
            assertThat(snapshot.summary().training().knownVolumeKg()).isEqualByComparingTo("80");assertThat(snapshot.summary().training().excluded()).isOne();
            assertThat(snapshot.summary().nutrition().kcalAverage().value()).isNull();assertThat(snapshot.timeZone()).isEqualTo("Pacific/Kiritimati");
            var json=JsonMapper.builder().build();
            String raw=json.writeValueAsString(Map.of("kind","JOURNAL_PERIOD","scope","PERIOD","fromDate",date,"toDate",date.plusDays(1),"fingerprint",snapshot.fingerprint(),"timeZone",snapshot.timeZone(),"entryVersion",0,"sourceVersion",0));
            var ref=json.readValue(raw,QuestionContextReference.class);
            var question=questions.execute(owner,epoch,new PersonalQuestionUseCase.Command(UUID.randomUUID(),PersonalQuestionUseCase.Action.CREATE,null,0,"Неделя","Как вести обед?",List.of(ref),null));
            assertThat(questions.details(owner,question.questionId()).references().getFirst().state()).isEqualTo("CURRENT");
            var otherEpoch=jdbc.queryForObject("SELECT lifecycle_epoch FROM users WHERE id=?",UUID.class,other);
            assertThatThrownBy(()->questions.execute(other,otherEpoch,new PersonalQuestionUseCase.Command(UUID.randomUUID(),PersonalQuestionUseCase.Action.CREATE,null,0,"Чужое","Не должно сохраниться",List.of(ref),null))).hasMessageContaining("CONTEXT_CHANGED");
            food.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.UPDATE_MEAL,receipt.targetId(),receipt.afterVersion(),new MealDraft(date.plusDays(3),meal.title(),null,meal.lines()),null,null,null,null));
            assertThat(overview.read(owner,date,date.plusDays(1)).summary().nutrition().meals()).isZero();
            assertThat(questions.details(owner,question.questionId()).references().getFirst().state()).isEqualTo("CHANGED");
            assertThatThrownBy(()->questions.execute(owner,epoch,new PersonalQuestionUseCase.Command(UUID.randomUUID(),PersonalQuestionUseCase.Action.CREATE,null,0,"Старая версия","Не должно сохраниться",List.of(ref),null))).hasMessageContaining("CONTEXT_CHANGED");
            assertThatThrownBy(()->overview.read(owner,date,date.plusDays(31))).hasMessageContaining("INVALID_OVERVIEW_PERIOD");
        }finally{jdbc.update("DELETE FROM users WHERE id IN (?,?)",owner,other);}
    }
}
