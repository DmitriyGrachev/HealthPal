package com.fit.fitnessapp.ai;

import com.fit.fitnessapp.ai.application.port.in.ConversationUseCase;
import com.fit.fitnessapp.ai.application.service.ConversationService;
import com.fit.fitnessapp.ai.adapter.out.persistence.ConversationJdbcAdapter;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.api.ChatCapabilityQuery;
import com.fit.fitnessapp.auth.adapter.out.persistence.OwnerContextJdbcAdapter;
import com.fit.fitnessapp.job.application.service.DurableJobService;
import com.fit.fitnessapp.support.NativePersonalTestDatabase;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import javax.sql.DataSource;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named="HEALTHPAL_CONTEXT_TEST_PG_URL",matches=".+")
class ConversationNativeIntegrationTest {
    static AnnotationConfigApplicationContext app;
    static JdbcTemplate jdbc;
    static ConversationUseCase conversations;
    static ModelStub model=new ModelStub();
    static class TestClock extends Clock {
        Instant now=Instant.parse("2026-09-19T12:00:00Z");
        public ZoneId getZone(){return ZoneOffset.UTC;}
        public Clock withZone(ZoneId zone){return Clock.fixed(now,zone);}
        public Instant instant(){return now;}
    }
    static TestClock clock=new TestClock();
    static class ModelStub implements com.fit.fitnessapp.ai.application.port.out.ConversationModelPort {
        Runnable during=()->{}; String lastInput=""; int calls;
        java.util.function.BiFunction<String,List<ChatToolDefinition>,Result> steps;
        public Result step(String system,String input,List<ChatToolDefinition> tools){
            if(steps==null)return generate(system,input);
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            calls++;lastInput=input;during.run();return steps.apply(input,tools);
        }
        public Result generate(String system,String input){
            assertThat(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            calls++;lastInput=input;during.run();
            return new Result("{\"blocks\":[{\"kind\":\"ANSWER\",\"text\":\"Ответ по контексту\",\"sourceAliases\":[\"F1\"]}],\"usedSourceAliases\":[\"F1\"]}",20L,30L);
        }
    }
    Long owner; UUID epoch;
    @Configuration @EnableTransactionManagement static class Transactions {}
    @BeforeAll static void start() throws Exception {
        DataSource ds=NativePersonalTestDatabase.prepare();
        new JdbcTemplate(ds).update("DELETE FROM users WHERE username LIKE 'chat-%'");
        app=new AnnotationConfigApplicationContext();
        app.registerBean(DataSource.class,()->ds);
        app.registerBean(JdbcTemplate.class,()->new JdbcTemplate(ds));
        app.registerBean(DataSourceTransactionManager.class,()->new DataSourceTransactionManager(ds));
        app.registerBean(Clock.class,()->clock);
        app.registerBean(com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.class,()->model);
        app.registerBean(AiProperties.class,()->new AiProperties("openrouter",null,Map.of(),"test","test",null,false,false));
        app.registerBean(ChatCapabilityQuery.class,()->()->new ChatCapabilityQuery.Capability("READY","CLOUD","test","stub"));
        app.register(Transactions.class,com.fit.fitnessapp.support.NativeQuestionConfiguration.class,OwnerContextJdbcAdapter.class,ConversationJdbcAdapter.class,
                DurableJobService.class,ConversationService.class,
                com.fit.fitnessapp.knowledge.adapter.out.persistence.PersonalContextEntryJdbcAdapter.class,
                com.fit.fitnessapp.knowledge.adapter.out.persistence.KnowledgeClaimJdbcRepositoryAdapter.class,
                com.fit.fitnessapp.knowledge.application.service.PersonalContextEntryService.class,
                com.fit.fitnessapp.knowledge.application.service.PersonalContextReader.class,
                com.fit.fitnessapp.knowledge.application.service.PersonalAnswerContextService.class,
                com.fit.fitnessapp.experiment.adapter.out.persistence.PersonalGoalJdbcAdapter.class,
                com.fit.fitnessapp.experiment.adapter.out.persistence.PersonalQuestionJdbcAdapter.class,
                com.fit.fitnessapp.nutrition.adapter.out.persistence.LegacyProfileJdbcAdapter.class,
                com.fit.fitnessapp.knowledge.application.service.ClaimUsageRecordingService.class,
                com.fit.fitnessapp.knowledge.application.service.KnowledgeMetrics.class,
                com.fit.fitnessapp.knowledge.application.service.PersonalAnswerUsageService.class,
                com.fit.fitnessapp.ai.adapter.out.persistence.ConversationExecutionJdbcAdapter.class,
                com.fit.fitnessapp.ai.application.service.ConversationContextService.class,
                com.fit.fitnessapp.ai.application.service.ChatAnswerPublicationService.class,
                com.fit.fitnessapp.ai.application.service.ChatAnswerValidator.class,
                com.fit.fitnessapp.ai.application.service.ChatTurnExecutor.class,
                com.fit.fitnessapp.ai.application.service.ChatTurnRecoveryService.class,
                com.fit.fitnessapp.ai.application.service.ConversationSourceChangeListener.class,
                com.fit.fitnessapp.knowledge.application.service.PersonalFactQueryService.class,
                com.fit.fitnessapp.experiment.application.service.PersonalGoalService.class,
                com.fit.fitnessapp.experiment.adapter.out.persistence.ExperimentJdbcRepositoryAdapter.class,
                com.fit.fitnessapp.ai.adapter.out.persistence.ChatToolOperationJdbcAdapter.class,
                com.fit.fitnessapp.ai.application.service.ChatCommandPolicy.class,
                com.fit.fitnessapp.ai.application.service.ChatToolRegistry.class,
                com.fit.fitnessapp.ai.application.service.PersonalChatTools.class,
                com.fit.fitnessapp.ai.application.service.GoalChatTools.class,
                com.fit.fitnessapp.ai.application.service.QuestionChatTools.class,
                com.fit.fitnessapp.ai.application.service.ReviewChatTools.class,
                com.fit.fitnessapp.ai.application.service.ChatToolOperationService.class,
                com.fit.fitnessapp.ai.application.service.ChatToolExecutionService.class,
                AiExecutionGuard.class,AiBudgetService.class);
        app.refresh(); jdbc=app.getBean(JdbcTemplate.class);conversations=app.getBean(ConversationUseCase.class);
    }
    @BeforeEach void createOwner() {
        model.during=()->{};model.calls=0;model.steps=null;clock.now=Instant.parse("2026-09-19T12:00:00Z");
        String name="chat-"+UUID.randomUUID();epoch=UUID.randomUUID();
        owner=jdbc.queryForObject("INSERT INTO users(username,email,password,lifecycle_epoch) VALUES(?,?,'test',?) RETURNING id",
                Long.class,name,name+"@example.test",epoch);
    }
    @AfterEach void cleanup(){jdbc.update("DELETE FROM users WHERE id=?",owner);}
    @AfterAll static void stop(){if(app!=null)app.close();}
    @Test void concurrentReplayAndConflictDoNotDuplicateTheAcceptedQuestion() throws Exception {
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var request=new ConversationUseCase.Submission(UUID.randomUUID(),"Когда тренироваться?",ChatContextScope.now());
        try(var threads=Executors.newVirtualThreadPerTaskExecutor()) {
            var gate=new CountDownLatch(1);
            var first=threads.submit(()->{gate.await();return conversations.submit(owner,epoch,conversation.id(),request);});
            var second=threads.submit(()->{gate.await();return conversations.submit(owner,epoch,conversation.id(),request);});
            gate.countDown();
            assertThat(first.get(10,TimeUnit.SECONDS).id()).isEqualTo(second.get(10,TimeUnit.SECONDS).id());
        }
        assertThat(count("ai_chat_turn")).isEqualTo(1);
        assertThat(count("ai_chat_message")).isEqualTo(1);
        assertThat(count("durable_jobs")).isEqualTo(1);
        assertThatThrownBy(()->conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(
                request.clientRequestId(),"Другой вопрос",request.context()))).hasMessageContaining("REQUEST_ID_REUSED");
        assertThatThrownBy(()->conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(
                UUID.randomUUID(),"Второй вопрос",request.context()))).hasMessageContaining("TURN_IN_PROGRESS");
    }
    @Test void enqueueFailureRollsBackTheWholeTurn() {
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        jdbc.execute("CREATE FUNCTION reject_chat_job() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'fixture'; END $$");
        jdbc.execute("CREATE TRIGGER reject_chat_job BEFORE INSERT ON durable_jobs FOR EACH ROW EXECUTE FUNCTION reject_chat_job()");
        try {
            assertThatThrownBy(()->conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(
                    UUID.randomUUID(),"Вопрос",ChatContextScope.now()))).isInstanceOf(RuntimeException.class);
            assertThat(count("ai_chat_turn")).isZero();assertThat(count("ai_chat_message")).isZero();
        } finally {jdbc.execute("DROP TRIGGER reject_chat_job ON durable_jobs");jdbc.execute("DROP FUNCTION reject_chat_job()");}
    }
    @Test void temporalManifestIgnoresUnrelatedPeriodsButDetectsCorrectedHistory() {
        var commands=app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class);
        var answers=app.getBean(com.fit.fitnessapp.knowledge.context.PersonalAnswerContext.class);
        var entry=commands.execute(owner,new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(
                UUID.randomUUID(),com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CREATE,
                null,0,null,null,"schedule.training","Вечером",LocalDate.parse("2026-01-01"),null,"UTC",null,false));
        var request=new com.fit.fitnessapp.knowledge.context.PersonalContextRequest(owner,
                com.fit.fitnessapp.knowledge.context.ContextPurpose.PERSONAL_CHAT,
                com.fit.fitnessapp.knowledge.context.PersonalContextRequest.Scope.PERIOD,LocalDate.parse("2026-02-01"),LocalDate.parse("2026-02-07"),null,false);
        var before=answers.prepare(request,16000).manifest();
        commands.execute(owner,new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(
                UUID.randomUUID(),com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CREATE,
                null,0,null,null,"context.other","Будущая поездка",LocalDate.parse("2027-01-01"),null,"UTC",null,false));
        assertThat(answers.fresh(owner,before)).isTrue();
        var stored=app.getBean(com.fit.fitnessapp.knowledge.adapter.out.persistence.PersonalContextEntryJdbcAdapter.class).find(owner,entry.entryId()).orElseThrow();
        commands.execute(owner,new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(
                UUID.randomUUID(),com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CORRECT,
                entry.entryId(),1,stored.segments().getFirst().id(),null,null,"Утром",LocalDate.parse("2026-01-01"),null,"UTC",null,false));
        assertThat(answers.fresh(owner,before)).isFalse();
    }
    @Test void scopedQueueLeavesReportsAloneAndFencesExpiredAttempts() {
        var jobs=app.getBean(com.fit.fitnessapp.job.DurableJobUseCase.class);
        Long report=jobs.createJob("WEEKLY_REPORT",owner,"{}","report:"+UUID.randomUUID());
        Long chat=jobs.createJob("CHAT_TURN",owner,"{}","chat:"+UUID.randomUUID());
        var first=jobs.claimNext("fixture",Duration.ofSeconds(90),Set.of("CHAT_TURN")).orElseThrow();
        assertThat(first.jobId()).isEqualTo(chat);
        assertThat(jobs.getJob(report).orElseThrow().status().name()).isEqualTo("PENDING");
        jdbc.update("UPDATE durable_jobs SET lease_expires_at=NOW()-INTERVAL '1 second' WHERE id=?",chat);
        jobs.recoverExpiredJobs(Set.of("CHAT_TURN"));
        var second=jobs.claimNext("fixture-2",Duration.ofSeconds(90),Set.of("CHAT_TURN")).orElseThrow();
        assertThat(jobs.completeJob(first)).isFalse();
        assertThat(jobs.failJob(second,com.fit.fitnessapp.job.JobFailure.of("PROVIDER_UNAVAILABLE"),false)).isTrue();
        assertThat(jobs.getJob(chat).orElseThrow().status().name()).isEqualTo("FAILED");
    }
    @Test void publicationRejectsAnAnswerWhoseContextChangedDuringTheProviderCall() {
        var entry=createFact();var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Когда?",ChatContextScope.now()));
        model.during=()->correct(entry,"Утром");execute(turn);
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).errorCode()).isEqualTo("CONTEXT_CHANGED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_chat_message WHERE turn_id=? AND role='ASSISTANT'",Long.class,turn.id())).isZero();
        model.during=()->{};
        var next=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Когда теперь?",ChatContextScope.now()));
        execute(next);
        assertThat(conversations.get(owner,epoch,conversation.id(),next.id()).status()).isEqualTo("COMPLETED");
        assertThat(model.lastInput).contains("Утром").doesNotContain("Вечером");
        correct(entry,"Днём");
        var third=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Новый режим?",ChatContextScope.now()));
        execute(third);
        assertThat(model.lastInput).contains("Днём").doesNotContain("Утром","Когда теперь?");
        assertThat(conversations.get(owner,epoch,conversation.id(),third.id()).historyOmitted()).isTrue();
    }
    @Test void forgetCleansDerivedHistoryAndCancellationCannotPublishLate() {
        var entry=createFact();var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var first=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Когда?",ChatContextScope.now()));execute(first);
        var second=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Почему?",ChatContextScope.now()));execute(second);
        assertThat(conversations.get(owner,epoch,conversation.id(),second.id()).historyTurnIds()).contains(first.id());
        app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class).execute(owner,
                new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(UUID.randomUUID(),
                        com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.FORGET,entry.entryId(),1,null,null,null,null,null,null,null,null,false));
        assertThat(conversations.history(owner,epoch,conversation.id(),null,30)).allSatisfy(t->{assertThat(t.redacted()).isTrue();assertThat(t.answerJson()).isNull();});
        var export=new com.fit.fitnessapp.ai.adapter.out.persistence.ConversationUserDataLifecycleParticipant(jdbc).exportData(owner);
        assertThat(export.toString()).doesNotContain("Ответ по контексту");
        createFact();
        var cancelled=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Отмена",ChatContextScope.now()));
        model.during=()->conversations.cancel(owner,epoch,conversation.id(),cancelled.id());execute(cancelled);
        assertThat(conversations.get(owner,epoch,conversation.id(),cancelled.id()).status()).isEqualTo("CANCELLED");
        assertThat(conversations.get(owner,epoch,conversation.id(),cancelled.id()).answerJson()).isNull();
    }
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans={true,false})
    void crossingAValidityBoundaryWhileGeneratingRejectsTheOldContext(boolean begins) {
        createFact();
        app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class).execute(owner,
                new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(UUID.randomUUID(),
                        com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CREATE,null,0,null,null,
                        "constraint.activity","Ограничение",LocalDate.parse(begins?"2026-09-20":"2026-09-01"),
                        begins?null:LocalDate.parse("2026-09-20"),"UTC",null,false));
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Когда?",ChatContextScope.now()));
        model.during=()->clock.now=Instant.parse("2026-09-20T00:00:00Z");execute(turn);
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).errorCode()).isEqualTo("CONTEXT_CHANGED");
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).answerJson()).isNull();
    }
    @Test void anOversizedMandatoryContextNeverCallsTheProvider() {
        var commands=app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class);
        for(int i=0;i<9;i++)commands.execute(owner,new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(
                UUID.randomUUID(),com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CREATE,
                null,0,null,null,"constraint.activity","x".repeat(2000),LocalDate.parse("2026-01-01"),null,"UTC",null,false));
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Когда?",ChatContextScope.now()));
        execute(turn);
        assertThat(model.calls).isZero();
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).errorCode()).isEqualTo("CONTEXT_TOO_LARGE");
    }
    @Test void deletingOwnerDuringProviderCallCannotRecreateAnyData() {
        createFact();var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Когда?",ChatContextScope.now()));
        model.during=()->jdbc.update("DELETE FROM users WHERE id=?",owner);execute(turn);
        assertThat(count("ai_chat_message")).isZero();assertThat(count("ai_chat_turn")).isZero();assertThat(count("durable_jobs")).isZero();
    }
    @Test void recoveredLeasePublishesOnceAndTerminalRecoveryDoesNotLeaveAnActiveTurn() {
        createFact();var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Когда?",ChatContextScope.now()));
        var jobs=app.getBean(com.fit.fitnessapp.job.DurableJobUseCase.class);
        var publication=app.getBean(com.fit.fitnessapp.ai.application.service.ChatAnswerPublicationService.class);
        var recovery=app.getBean(com.fit.fitnessapp.ai.application.service.ChatTurnRecoveryService.class);
        var first=jobs.claimJob(turn.jobId(),"first",Duration.ofSeconds(90)).orElseThrow();var prepared=publication.begin(first);
        jdbc.update("UPDATE durable_jobs SET lease_expires_at=NOW()-INTERVAL '1 second' WHERE id=?",turn.jobId());
        jobs.recoverExpiredJobs(Set.of("CHAT_TURN"));recovery.recover();
        var second=jobs.claimJob(turn.jobId(),"second",Duration.ofSeconds(90)).orElseThrow();var current=publication.begin(second);
        var answer=new ChatAnswer(List.of(new ChatAnswer.Block("ANSWER","Ответ",List.of("F1"))),List.of("F1"));
        assertThat(publication.publish(first,prepared,answer)).isFalse();
        assertThat(publication.publish(second,current,answer)).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM ai_chat_message WHERE turn_id=? AND role='ASSISTANT'",Long.class,turn.id())).isEqualTo(1);
        var next=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Ещё?",ChatContextScope.now()));
        var failed=jobs.claimJob(next.jobId(),"failed",Duration.ofSeconds(90)).orElseThrow();publication.begin(failed);
        jobs.failJob(failed,com.fit.fitnessapp.job.JobFailure.of("PROVIDER_UNAVAILABLE"),false);recovery.recover();
        assertThat(conversations.get(owner,epoch,conversation.id(),next.id()).status()).isEqualTo("FAILED");
    }
    com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Receipt createFact(){
        return app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class).execute(owner,
                new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(UUID.randomUUID(),
                        com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CREATE,null,0,null,null,
                        "schedule.training","Вечером",LocalDate.parse("2026-01-01"),null,"UTC",null,false));
    }
    void correct(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Receipt entry,String value){
        var stored=app.getBean(com.fit.fitnessapp.knowledge.adapter.out.persistence.PersonalContextEntryJdbcAdapter.class).find(owner,entry.entryId()).orElseThrow();
        app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class).execute(owner,
                new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(UUID.randomUUID(),
                        com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CORRECT,entry.entryId(),stored.version(),
                        stored.segments().getFirst().id(),null,null,value,LocalDate.parse("2026-01-01"),null,"UTC",null,false));
    }
    void execute(ChatTurn turn){
        var claim=app.getBean(com.fit.fitnessapp.job.DurableJobUseCase.class).claimJob(turn.jobId(),"fixture",Duration.ofSeconds(90)).orElseThrow();
        app.getBean(com.fit.fitnessapp.ai.application.service.ChatTurnExecutor.class).executeClaim(claim);
    }
    @Test void toolCommandAndInteractionReceiptCommitTogetherAndReplayIsStable() {
        var tools=app.getBean(com.fit.fitnessapp.ai.application.service.ChatToolOperationService.class);
        var execution=app.getBean(com.fit.fitnessapp.ai.application.service.ChatToolExecutionService.class);
        var registry=app.getBean(com.fit.fitnessapp.ai.application.service.ChatToolRegistry.class);
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Запомни: с 2026-09-19 вечером",ChatContextScope.now()));
        var claim=app.getBean(com.fit.fitnessapp.job.DurableJobUseCase.class).claimJob(turn.jobId(),"tools",Duration.ofSeconds(90)).orElseThrow();
        var prepared=app.getBean(com.fit.fitnessapp.ai.application.service.ChatAnswerPublicationService.class).begin(claim);
        var context=registry.context(owner,prepared,turn);
        tools.propose(claim,context,List.of(new ChatToolProposal("personal_create","{\"key\":\"schedule.training\",\"value\":\"вечером\"}")));
        var operation=tools.operations(owner,turn.id()).getFirst();
        jdbc.execute("CREATE FUNCTION reject_tool_receipt() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.status='APPLIED' THEN RAISE EXCEPTION 'fixture'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reject_tool_receipt BEFORE UPDATE ON ai_chat_tool_operation FOR EACH ROW EXECUTE FUNCTION reject_tool_receipt()");
        try {
            assertThatThrownBy(()->execution.execute(claim,operation.id())).isInstanceOf(RuntimeException.class);
            assertThat(count("knowledge_personal_entries")).isZero();
            assertThat(count("knowledge_personal_entry_operations")).isZero();
        } finally {jdbc.execute("DROP TRIGGER reject_tool_receipt ON ai_chat_tool_operation");jdbc.execute("DROP FUNCTION reject_tool_receipt()");}
        var first=execution.execute(claim,operation.id());var replay=execution.execute(claim,operation.id());
        assertThat(replay.id()).isEqualTo(first.id());assertThat(first.status()).isEqualTo("APPLIED");
        assertThat(count("knowledge_personal_entries")).isEqualTo(1);assertThat(count("knowledge_personal_entry_operations")).isEqualTo(1);
        app.getBean(com.fit.fitnessapp.job.DurableJobUseCase.class).failJob(claim,com.fit.fitnessapp.job.JobFailure.of("PROVIDER_UNAVAILABLE"),false);
        app.getBean(com.fit.fitnessapp.ai.application.service.ChatTurnRecoveryService.class).recover();
        var recovered=conversations.get(owner,epoch,conversation.id(),turn.id());
        assertThat(recovered.status()).isEqualTo("COMPLETED");assertThat(recovered.errorCode()).isEqualTo("EXPLANATION_UNAVAILABLE");
        var outcome=ChatJson.read(first.outcomeJson(),ChatActionOutcome.class);
        var fact=app.getBean(com.fit.fitnessapp.knowledge.context.PersonalFactQuery.class).target(owner,outcome.entryId());
        app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class).execute(owner,
                new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(UUID.randomUUID(),
                        com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.CORRECT,fact.id(),fact.version(),fact.segments().getFirst().segmentId(),null,null,"Днём",LocalDate.parse("2026-09-19"),null,"UTC",null,false));
        assertThatThrownBy(()->tools.undo(owner,epoch,conversation.id(),first.id(),UUID.randomUUID())).hasMessageContaining("VERSION_CONFLICT");
        assertThat(app.getBean(com.fit.fitnessapp.knowledge.context.PersonalFactQuery.class).target(owner,fact.id()).segments().getFirst().value()).isEqualTo("Днём");
        assertThat(tools.operations(owner,turn.id())).hasSize(1);
    }
    @Test void committedActionSurvivesExplanationFailureAndCanBeUndoneOnce() {
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Запомни: с 2026-09-19 вечером",ChatContextScope.now()));
        model.steps=(input,definitions)->{
            if(model.calls==1)return new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("personal_create","{\"key\":\"schedule.training\",\"value\":\"вечером\"}")));
            assertThat(definitions).isEmpty();throw new ChatException("MODEL_UNAVAILABLE");
        };
        execute(turn);
        var current=conversations.get(owner,epoch,conversation.id(),turn.id());
        assertThat(current.status()).isEqualTo("COMPLETED");assertThat(current.errorCode()).isEqualTo("EXPLANATION_UNAVAILABLE");
        var tools=app.getBean(com.fit.fitnessapp.ai.application.service.ChatToolOperationService.class);
        var operation=tools.operations(owner,turn.id()).getFirst();assertThat(operation.status()).isEqualTo("APPLIED");
        UUID request=UUID.randomUUID();var undo=tools.undo(owner,epoch,conversation.id(),operation.id(),request);
        assertThat(tools.undo(owner,epoch,conversation.id(),operation.id(),request).id()).isEqualTo(undo.id());
        assertThat(tools.operations(owner,turn.id()).getFirst().status()).isEqualTo("UNDONE");
        assertThat(count("knowledge_personal_entry_operations")).isEqualTo(2);
    }
    @Test void clarificationAndConfirmationResumeSavedIntentWithoutRepeatingCommands() {
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Запомни: вечером",ChatContextScope.now()));
        model.steps=(input,definitions)->new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("personal_create","{\"key\":\"schedule.training\",\"value\":\"вечером\"}")));
        execute(turn);
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).status()).isEqualTo("WAITING_INPUT");
        assertThat(count("knowledge_personal_entries")).isZero();
        var tools=app.getBean(com.fit.fitnessapp.ai.application.service.ChatToolOperationService.class);
        var request=new com.fit.fitnessapp.ai.application.service.ChatToolOperationService.Continuation(UUID.randomUUID(),0,"CLARIFY","с 2026-09-19");
        var resumed=tools.continueTurn(owner,epoch,conversation.id(),turn.id(),request);
        assertThat(tools.continueTurn(owner,epoch,conversation.id(),turn.id(),request).jobId()).isEqualTo(resumed.jobId());
        model.steps=(input,definitions)->definitions.isEmpty()?new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result("{\"blocks\":[{\"kind\":\"ANSWER\",\"text\":\"Готово\",\"sourceAliases\":[]}],\"usedSourceAliases\":[]}",1L,1L):
                new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("personal_create","{\"key\":\"schedule.training\",\"value\":\"вечером\"}")));
        execute(resumed);
        assertThat(count("knowledge_personal_entries")).isEqualTo(1);
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).status()).isEqualTo("COMPLETED");
        conversations.delete(owner,epoch,conversation.id());
        assertThat(count("durable_jobs")).isZero();assertThat(count("knowledge_personal_entries")).isEqualTo(1);
    }
    @Test void cancellationDuringToolPlanningFencesTheWrite() {
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Запомни: с 2026-09-19 вечером",ChatContextScope.now()));
        model.steps=(input,definitions)->new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("personal_create","{\"key\":\"schedule.training\",\"value\":\"вечером\"}")));
        model.during=()->conversations.cancel(owner,epoch,conversation.id(),turn.id());execute(turn);
        assertThat(count("knowledge_personal_entries")).isZero();assertThat(count("ai_chat_tool_operation")).isZero();
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).status()).isEqualTo("CANCELLED");
    }
    @Test void confirmationExecutesSavedProposalEvenWhenModelLaterSuggestsDifferentArguments() {
        createFact();var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Исправь время тренировок на утро",ChatContextScope.now()));
        model.steps=(input,definitions)->new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("personal_correct","{\"sourceAlias\":\"F1\",\"value\":\"Утром\"}")));
        execute(turn);
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).status()).isEqualTo("WAITING_INPUT");
        var tools=app.getBean(com.fit.fitnessapp.ai.application.service.ChatToolOperationService.class);
        var proposal=tools.operations(owner,turn.id()).getFirst();assertThat(proposal.plan().details()).anyMatch(s->s.contains("Было: Вечером"));
        var request=new com.fit.fitnessapp.ai.application.service.ChatToolOperationService.Continuation(UUID.randomUUID(),0,"CONFIRM",null);
        var resumed=tools.continueTurn(owner,epoch,conversation.id(),turn.id(),request);
        assertThat(tools.continueTurn(owner,epoch,conversation.id(),turn.id(),request).jobId()).isEqualTo(resumed.jobId());
        model.steps=(input,definitions)->{assertThat(definitions).isEmpty();throw new ChatException("MODEL_UNAVAILABLE");};
        execute(resumed);
        var applied=tools.operations(owner,turn.id()).getFirst();assertThat(applied.id()).isEqualTo(proposal.id());assertThat(applied.status()).isEqualTo("APPLIED");
        var outcome=ChatJson.read(applied.outcomeJson(),ChatActionOutcome.class);
        var facts=app.getBean(com.fit.fitnessapp.knowledge.context.PersonalFactQuery.class);
        assertThat(facts.target(owner,outcome.entryId()).segments().getFirst().value()).isEqualTo("Утром");
        app.getBean(com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.class).execute(owner,
                new com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Command(UUID.randomUUID(),
                        com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.Action.FORGET,outcome.entryId(),outcome.afterVersion(),null,null,null,null,null,null,null,null,false));
        assertThat(tools.operations(owner,turn.id())).allSatisfy(op->{assertThat(op.status()).isEqualTo("REDACTED");assertThat(op.plan()).isNull();assertThat(op.outcomeJson()).isNull();});
        assertThatThrownBy(()->tools.undo(owner,epoch,conversation.id(),applied.id(),UUID.randomUUID())).hasMessageContaining("UNDO_CONFLICT");
    }
    @Test void questionPreviewCommitsOnceAndDecisionsInvalidateCanonicalContext() {
        var conversation=conversations.create(owner,epoch,UUID.randomUUID());
        var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Сохрани вопрос о времени тренировок",ChatContextScope.now()));
        model.steps=(input,definitions)->definitions.isEmpty()
            ? new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(ChatJson.write(new ChatAnswer(List.of(new ChatAnswer.Block("ANSWER","Вопрос сохранён",List.of("Q1"))),List.of("Q1"))),1L,1L)
            : new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("question_create",ChatJson.write(Map.of("title","Время тренировок","problemStatement","Когда удобнее тренироваться")))));
        execute(turn);
        assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).status()).isEqualTo("WAITING_INPUT");
        assertThat(count("investigations")).isZero();
        var tools=app.getBean(com.fit.fitnessapp.ai.application.service.ChatToolOperationService.class);
        var confirm=new com.fit.fitnessapp.ai.application.service.ChatToolOperationService.Continuation(UUID.randomUUID(),0,"CONFIRM",null);
        var resumed=tools.continueTurn(owner,epoch,conversation.id(),turn.id(),confirm);
        execute(resumed);
        assertThat(tools.continueTurn(owner,epoch,conversation.id(),turn.id(),confirm).id()).isEqualTo(turn.id());
        var op=tools.operations(owner,turn.id()).getFirst();assertThat(op.status()).isEqualTo("APPLIED");
        long id=ChatJson.MAPPER.readTree(op.outcomeJson()).path("resource").path("id").asLong();
        var questions=app.getBean(com.fit.fitnessapp.experiment.application.port.in.PersonalQuestionUseCase.class);
        var details=questions.details(owner,id);assertThat(details.conversations()).containsExactly(conversation.id());
        assertThat(count("investigations")).isEqualTo(1);assertThat(count("knowledge_personal_entries")).isZero();
        var contexts=app.getBean(com.fit.fitnessapp.knowledge.context.PersonalAnswerContext.class);
        var now=contexts.prepare(new com.fit.fitnessapp.knowledge.context.PersonalContextRequest(owner,com.fit.fitnessapp.knowledge.context.ContextPurpose.PERSONAL_CHAT,
            com.fit.fitnessapp.knowledge.context.PersonalContextRequest.Scope.NOW,null,null,null,false),16000);
        assertThat(now.manifest().sources()).anyMatch(source->source.kind().equals("QUESTION") && source.id().equals(id));
        var decide=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Сохрани решение пока ничего не менять",ChatContextScope.now()));
        model.steps=(input,definitions)->definitions.isEmpty()
            ? new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(ChatJson.write(new ChatAnswer(List.of(new ChatAnswer.Block("ANSWER","Решение сохранено",List.of("Q1"))),List.of("Q1"))),1L,1L)
            : new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("question_decide",ChatJson.write(Map.of("sourceAlias","Q1","actionKind","NO_CHANGE","decisionDate","2026-09-19","reason","Хочу сначала понаблюдать")))));
        execute(decide);assertThat(conversations.get(owner,epoch,conversation.id(),decide.id()).status()).isEqualTo("WAITING_INPUT");
        execute(tools.continueTurn(owner,epoch,conversation.id(),decide.id(),new com.fit.fitnessapp.ai.application.service.ChatToolOperationService.Continuation(UUID.randomUUID(),0,"CONFIRM",null)));
        assertThat(questions.details(owner,id).question().currentDecision().actionKind()).isEqualTo("NO_CHANGE");
        assertThat(contexts.fresh(owner,now.manifest())).isFalse();
        assertThat(contexts.prepare(new com.fit.fitnessapp.knowledge.context.PersonalContextRequest(owner,com.fit.fitnessapp.knowledge.context.ContextPurpose.PERSONAL_CHAT,
            com.fit.fitnessapp.knowledge.context.PersonalContextRequest.Scope.PERIOD,LocalDate.parse("2026-09-01"),LocalDate.parse("2026-09-19"),null,false),16000).manifest().sources()).noneMatch(source->source.kind().equals("QUESTION"));
        assertThat(ChatJson.MAPPER.readTree(tools.operations(owner,decide.id()).getFirst().outcomeJson()).path("undoEligible").asBoolean()).isFalse();
        var reviewTurn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Назначь пересмотр вопроса завтра в 09:00",ChatContextScope.now()));
        model.steps=(input,definitions)->definitions.isEmpty()
            ? new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(ChatJson.write(new ChatAnswer(List.of(new ChatAnswer.Block("ANSWER","Пересмотр назначен",List.of("Q1"))),List.of("Q1"))),1L,1L)
            : new com.fit.fitnessapp.ai.application.port.out.ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("review_schedule",ChatJson.write(Map.of("sourceAlias","Q1","localTime","09:00")))));
        execute(reviewTurn);
        assertThat(conversations.get(owner,epoch,conversation.id(),reviewTurn.id()).status()).isEqualTo("WAITING_INPUT");
        assertThat(count("investigation_reviews")).isZero();
        execute(tools.continueTurn(owner,epoch,conversation.id(),reviewTurn.id(),new com.fit.fitnessapp.ai.application.service.ChatToolOperationService.Continuation(UUID.randomUUID(),0,"CONFIRM",null)));
        var review=app.getBean(com.fit.fitnessapp.experiment.query.QuestionReviewQuery.class).active(owner,id).orElseThrow();
        assertThat(review.dueAt()).isEqualTo(Instant.parse("2026-09-20T09:00:00Z"));
        assertThat(model.lastInput).contains("activeReview");
        conversations.delete(owner,epoch,conversation.id());
        assertThat(questions.details(owner,id).decisions()).hasSize(1);assertThat(questions.details(owner,id).conversations()).isEmpty();
    }
    long count(String table){return jdbc.queryForObject("SELECT count(*) FROM "+table+" WHERE user_id=?",Long.class,owner);}
}
