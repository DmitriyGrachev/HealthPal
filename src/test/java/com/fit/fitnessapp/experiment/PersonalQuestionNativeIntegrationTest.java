package com.fit.fitnessapp.experiment;

import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.experiment.api.QuestionContextReference;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase;
import com.fit.fitnessapp.knowledge.context.PersonalFactQuery;
import com.fit.fitnessapp.support.NativePersonalTestApplication;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(classes=NativePersonalTestApplication.class,properties="app.jobs.worker.enabled=false") @ActiveProfiles("local")
@EnabledIfEnvironmentVariable(named="HEALTHPAL_CONTEXT_TEST_PG_URL",matches=".+")
class PersonalQuestionNativeIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry)throws Exception {
        NativePersonalTestApplication.properties().forEach((k,v)->registry.add(k,()->v));
    }
    @Autowired PersonalQuestionUseCase questions;@Autowired QuestionDecisionUseCase decisions;@Autowired PersonalQuestionQuery query;
    @Autowired JdbcTemplate jdbc;@Autowired PersonalContextCommandUseCase facts;@Autowired PersonalFactQuery factQuery;
    Long owner;UUID epoch;
    @BeforeEach void owner(){epoch=UUID.randomUUID();String name="question-"+UUID.randomUUID();owner=jdbc.queryForObject(
            "INSERT INTO users(username,email,password,lifecycle_epoch) VALUES(?,?,'fixture',?) RETURNING id",Long.class,name,name+"@example.invalid",epoch);}
    @AfterEach void cleanup(){jdbc.update("DELETE FROM users WHERE id=?",owner);}
    PersonalQuestionUseCase.Command createCommand(){return new PersonalQuestionUseCase.Command(UUID.randomUUID(),PersonalQuestionUseCase.Action.CREATE,null,0,
            "Когда тренироваться?","Как выбрать удобное время?",List.of(),null);}
    @Test void questionWithoutExperimentHasVersionedChoicesStableReplayAndOwnerIsolation() {
        var create=createCommand();var created=questions.execute(owner,epoch,create);
        assertThat(questions.execute(owner,epoch,create)).isEqualTo(created);
        var keep=new QuestionDecisionUseCase.Command(UUID.randomUUID(),created.questionId(),0,null,"NO_CHANGE",null,"Сначала понаблюдаю",LocalDate.now(ZoneOffset.UTC),List.of());
        var kept=decisions.execute(owner,epoch,keep);
        var change=new QuestionDecisionUseCase.Command(UUID.randomUUID(),created.questionId(),1,kept.decisionId(),"ACTION","Попробую утренние тренировки","Так удобнее",LocalDate.now(ZoneOffset.UTC),List.of());
        var changed=decisions.execute(owner,epoch,change);
        assertThat(changed.afterVersion()).isEqualTo(2);
        assertThat(decisions.execute(owner,epoch,keep)).isEqualTo(kept);
        assertThat(questions.execute(owner,epoch,create)).isEqualTo(created);
        var detail=questions.details(owner,created.questionId());
        assertThat(detail.decisions()).hasSize(2);
        assertThat(detail.question().currentDecision().supersedesDecisionId()).isEqualTo(kept.decisionId());
        assertThat(detail.question().currentDecision().actionText()).isEqualTo("Попробую утренние тренировки");
        assertThatThrownBy(()->decisions.execute(owner,epoch,new QuestionDecisionUseCase.Command(UUID.randomUUID(),created.questionId(),1,kept.decisionId(),"NO_CHANGE",null,null,LocalDate.now(ZoneOffset.UTC),List.of())))
                .hasMessage("VERSION_CONFLICT");
        assertThatThrownBy(()->questions.execute(owner,UUID.randomUUID(),createCommand())).hasMessage("NOT_FOUND");
        assertThat(query.find(owner+1,created.questionId())).isEmpty();
        assertThatThrownBy(()->questions.details(owner+1,created.questionId())).hasMessage("NOT_FOUND");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM experiments WHERE user_id=?",Long.class,owner)).isZero();
        assertThat(query.decisions(owner,created.questionId())).hasSize(2);
        var lifecycle=new com.fit.fitnessapp.experiment.adapter.out.persistence.ExperimentUserDataLifecycleParticipant(jdbc);
        assertThat((List<?>)lifecycle.exportData(owner).values().get("questionDecisions")).hasSize(2);
        assertThat((List<?>)lifecycle.exportData(owner).values().get("questionCommandResults")).hasSize(3);
        lifecycle.deleteData(owner);
        assertThat(query.find(owner,created.questionId())).isEmpty();
        assertThat(decisions.receipt(owner,keep.commandId())).isEmpty();
    }
    @Test void historicalReferenceIsRecordedWithoutTextAndForgettingDoesNotEraseOwnChoice() {
        var fact=facts.execute(owner,new PersonalContextCommandUseCase.Command(UUID.randomUUID(),PersonalContextCommandUseCase.Action.CREATE,null,0,null,null,
                "schedule.training","Вечером в прошлом",LocalDate.parse("2026-01-01"),LocalDate.parse("2026-02-01"),"UTC",null,false));
        var view=factQuery.target(owner,fact.entryId()).segments().getFirst();
        var ref=new QuestionContextReference(view.entryId(),view.segmentId(),view.claimId(),view.entryVersion(),view.sourceVersion(),"PERIOD",LocalDate.parse("2026-01-10"),LocalDate.parse("2026-01-20"));
        var question=questions.execute(owner,epoch,createCommand());
        var command=new QuestionDecisionUseCase.Command(UUID.randomUUID(),question.questionId(),0,null,"NO_CHANGE",null,"Мой выбор",LocalDate.now(ZoneOffset.UTC),List.of(ref));
        var result=decisions.execute(owner,epoch,command);
        assertThat(questions.details(owner,question.questionId()).decisions().getFirst().references().getFirst().state()).isEqualTo("CURRENT");
        assertThat(jdbc.queryForObject("SELECT reference::text FROM investigation_context_links WHERE user_id=?",String.class,owner)).doesNotContain("Вечером");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM knowledge_claim_usage WHERE user_id=? AND purpose='QUESTION_DECISION'",Long.class,owner)).isEqualTo(1);
        facts.execute(owner,new PersonalContextCommandUseCase.Command(UUID.randomUUID(),PersonalContextCommandUseCase.Action.FORGET,fact.entryId(),1,null,null,null,null,null,null,null,null,false));
        var detail=questions.details(owner,question.questionId());
        assertThat(detail.decisions().getFirst().references().getFirst().state()).isEqualTo("FORGOTTEN");
        assertThat(detail.decisions().getFirst().references().getFirst().value()).isNull();
        assertThat(detail.question().currentDecision().reason()).isEqualTo("Мой выбор");
        assertThatThrownBy(()->decisions.execute(owner,epoch,new QuestionDecisionUseCase.Command(UUID.randomUUID(),question.questionId(),1,result.decisionId(),"ACTION","Другой выбор",null,LocalDate.now(ZoneOffset.UTC),List.of(ref))))
                .hasMessage("CONTEXT_CHANGED");
        assertThat(query.decisions(owner,question.questionId())).hasSize(1);assertThat(query.find(owner,question.questionId()).orElseThrow().version()).isEqualTo(1);
    }
}
