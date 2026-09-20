package com.fit.fitnessapp.experiment;
import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.experiment.query.QuestionReviewQuery;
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
class QuestionReviewNativeIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry)throws Exception {NativePersonalTestApplication.properties().forEach((k,v)->registry.add(k,()->v));}
    @Autowired PersonalQuestionUseCase questions;@Autowired QuestionReviewUseCase commands;@Autowired QuestionReviewQuery query;@Autowired JdbcTemplate jdbc;
    @Autowired com.fit.fitnessapp.experiment.application.service.TodayQueryService today;
    Long owner;UUID epoch;
    @BeforeEach void owner(){epoch=UUID.randomUUID();String name="review-"+UUID.randomUUID();owner=jdbc.queryForObject(
        "INSERT INTO users(username,email,password,lifecycle_epoch) VALUES(?,?,'fixture',?) RETURNING id",Long.class,name,name+"@example.invalid",epoch);}
    @AfterEach void cleanup(){jdbc.update("DELETE FROM users WHERE id=?",owner);}
    @Test void schedulingReplayMovingAndQuestionClosureRemainAtomicAndOwnerScoped(){
        var question=questions.execute(owner,epoch,new PersonalQuestionUseCase.Command(UUID.randomUUID(),PersonalQuestionUseCase.Action.CREATE,null,0,"Режим","Как удобнее",List.of(),null));
        Long q=question.questionId();LocalDate tomorrow=LocalDate.now(ZoneOffset.UTC).plusDays(1);
        var schedule=new QuestionReviewUseCase.Command(UUID.randomUUID(),QuestionReviewUseCase.Action.SCHEDULE,q,0,null,null,null,tomorrow,LocalTime.of(9,0),"UTC",null,null);
        var first=commands.execute(owner,epoch,schedule);
        assertThat(commands.execute(owner,epoch,schedule)).isEqualTo(first);
        assertThat(query.active(owner,q).orElseThrow().status()).isEqualTo("SCHEDULED");
        assertThat(today.read(owner).nextReview().id()).isEqualTo(first.reviewId());
        assertThat(today.read(owner).dueReview()).isNull();
        assertThatThrownBy(()->commands.execute(owner,epoch,new QuestionReviewUseCase.Command(UUID.randomUUID(),QuestionReviewUseCase.Action.SCHEDULE,q,1,null,null,null,tomorrow,LocalTime.of(10,0),"UTC",null,null))).hasMessage("REVIEW_ALREADY_SCHEDULED");
        var moved=commands.execute(owner,epoch,new QuestionReviewUseCase.Command(UUID.randomUUID(),QuestionReviewUseCase.Action.RESCHEDULE,q,1,first.reviewId(),0L,null,tomorrow.plusDays(1),LocalTime.of(11,0),"UTC",null,null));
        assertThat(moved.reviewId()).isEqualTo(first.reviewId());assertThat(moved.afterVersion()).isEqualTo(1);
        var due=query.find(owner,first.reviewId()).orElseThrow().dueAt();
        jdbc.update("UPDATE users SET time_zone='Europe/Chisinau' WHERE id=?",owner);
        assertThat(query.find(owner,first.reviewId()).orElseThrow().dueAt()).isEqualTo(due);
        assertThatThrownBy(()->commands.execute(owner,epoch,new QuestionReviewUseCase.Command(UUID.randomUUID(),QuestionReviewUseCase.Action.CANCEL,q,1,first.reviewId(),0L,null,null,null,null,null,null))).hasMessage("VERSION_CONFLICT");
        commands.execute(owner,epoch,new QuestionReviewUseCase.Command(UUID.randomUUID(),QuestionReviewUseCase.Action.CANCEL,q,2,first.reviewId(),1L,null,null,null,null,null,null));
        assertThat(query.active(owner,q)).isEmpty();
        commands.execute(owner,epoch,new QuestionReviewUseCase.Command(UUID.randomUUID(),QuestionReviewUseCase.Action.SCHEDULE,q,3,null,null,null,tomorrow,LocalTime.of(10,0),"Europe/Chisinau",null,null));
        questions.execute(owner,epoch,new PersonalQuestionUseCase.Command(UUID.randomUUID(),PersonalQuestionUseCase.Action.ARCHIVE,q,4,null,null,List.of(),null));
        assertThat(query.active(owner,q)).isEmpty();
        assertThat(query.history(owner,q)).hasSize(2).allSatisfy(review->assertThat(review.status()).isEqualTo("CANCELLED"));
        assertThat(today.read(owner).nextReview()).isNull();assertThat(today.read(owner).scheduledCount()).isZero();
        assertThat(commands.execute(owner,epoch,schedule)).isEqualTo(first);
        assertThat(query.find(owner+1,first.reviewId())).isEmpty();
        assertThatThrownBy(()->commands.execute(owner,UUID.randomUUID(),schedule)).hasMessage("NOT_FOUND");
        var lifecycle=new com.fit.fitnessapp.experiment.adapter.out.persistence.ExperimentUserDataLifecycleParticipant(jdbc);
        assertThat((List<?>)lifecycle.exportData(owner).values().get("questionReviews")).hasSize(2);
        lifecycle.deleteData(owner);assertThat(query.find(owner,first.reviewId())).isEmpty();
    }
}
