package com.fit.fitnessapp.ai;

import com.fit.fitnessapp.ai.application.service.*;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.knowledge.context.*;
import com.fit.fitnessapp.nutrition.*;
import com.fit.fitnessapp.support.AbstractPostgresIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.fit.fitnessapp.ai.application.port.in.ConversationUseCase;
import com.fit.fitnessapp.ai.application.port.out.ConversationModelPort;
import com.fit.fitnessapp.api.ChatCapabilityQuery;
import com.fit.fitnessapp.job.DurableJobUseCase;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class JournalChatNativeIntegrationTest extends AbstractPostgresIntegrationTest {
    @Autowired NutritionJournal nutrition;
    @Autowired com.fit.fitnessapp.workout.WorkoutJournal workouts;
    @Autowired PersonalAnswerContext contexts;
    @Autowired ChatToolRegistry tools;
    @Autowired JdbcTemplate jdbc;
    @Autowired ConversationUseCase conversations;
    @Autowired ChatToolOperationService operations;
    @Autowired ChatTurnExecutor executor;
    @Autowired DurableJobUseCase jobs;
    @MockitoBean ConversationModelPort model;
    @MockitoBean ChatCapabilityQuery capability;

    @Test void journalContextAndConfirmedCommandsUseRealSnapshotsVersionsAndUndo() {
        UUID epoch=UUID.randomUUID();String name="journal-chat-"+UUID.randomUUID();
        Long owner=jdbc.queryForObject("INSERT INTO users(username,email,password,lifecycle_epoch,time_zone) VALUES(?,?,'unused',?,'UTC') RETURNING id",Long.class,name,name+"@example.invalid",epoch);
        LocalDate date=LocalDate.of(2026,9,18);
        try {
            var food=nutrition.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.CREATE_FOOD,null,null,null,
                new FoodSpec("Йогурт",new BigDecimal("100"),FoodSpec.Unit.G,null,new FoodSpec.Macros(new BigDecimal("65"),null,null,null),FoodSpec.NumberSource.LABEL),null,null,null));
            var request=new PersonalContextRequest(owner,ContextPurpose.PERSONAL_CHAT,PersonalContextRequest.Scope.PERIOD,date,date,null,false);
            var prepared=contexts.prepare(request,16000);
            assertThat(prepared.manifest().sources()).anyMatch(s->s.kind().equals("JOURNAL_DAY"));
            for(var source:prepared.manifest().sources())if(source.kind().startsWith("JOURNAL_") || source.kind().equals("FOOD_CATALOG"))
                assertThat(((Map<?,?>)contexts.source(owner,prepared.manifest(),source.alias())).get("changed")).isEqualTo(false);
            assertThat(ChatJson.write(prepared.data())).contains("Йогурт").doesNotContain("accessToken","food_entries");
            var context=new ChatToolContext(new PreparedConversationContext(UUID.randomUUID(),prepared.manifest(),List.of(),"",ChatJson.write(Map.of("canonical",prepared.data())),false),Map.of(),List.of(),"Запиши 2026-09-18 завтрак йогурт 150 г",UUID.randomUUID());
            UUID id=UUID.randomUUID();
            var plan=tools.normalize(owner,id,new ChatToolProposal("meal_create",ChatJson.write(Map.of("date",date,"title","Завтрак","lines",List.of(Map.of("foodId",food.targetId(),"quantity",150,"unit","G"))))),context);
            assertThat(plan.forcePreview()).isTrue();
            assertThat(nutrition.day(owner,date).meals()).isEmpty();
            var result=tools.execute(owner,plan);
            assertThat(tools.execute(owner,plan)).isEqualTo(result);
            assertThat(nutrition.day(owner,date).totals().kcal().knownTotal()).isEqualByComparingTo("97.5");
            assertThat(nutrition.day(owner,date).totals().proteinG().missingLines()).isOne();
            assertThat(contexts.fresh(owner,prepared.manifest())).isFalse();
            var operation=new ChatToolOperation(id,context.conversationId(),context.prepared().turnId(),0,0,plan.tool(),"APPLIED",plan,ChatJson.write(result),null,Instant.now(),Instant.now(),null);
            var undo=tools.undoPlan(owner,UUID.randomUUID(),operation);tools.execute(owner,undo);
            assertThat(nutrition.day(owner,date).meals()).isEmpty();
            var missing=tools.normalize(owner,UUID.randomUUID(),new ChatToolProposal("meal_delete","{}"),context);
            assertThat(missing.clarification()).isNotBlank();
            assertThatThrownBy(()->tools.normalize(owner,UUID.randomUUID(),new ChatToolProposal("meal_delete",ChatJson.write(Map.of("targetId",UUID.randomUUID()))),context)).hasMessageContaining("MODEL_TOOL_INVALID");
            var exercises=List.of(Map.of("name","Жим","sets",List.of(Map.of("reps",8))));
            var trainingPlan=tools.normalize(owner,UUID.randomUUID(),new ChatToolProposal("workout_create",ChatJson.write(Map.of("date",date,"title","Жим","exercises",exercises))),context);
            var training=tools.execute(owner,trainingPlan);
            assertThat(workouts.day(owner,date).unknownWeightSets()).isOne();
            var fresh=contexts.prepare(request,16000);
            var freshContext=new ChatToolContext(new PreparedConversationContext(UUID.randomUUID(),fresh.manifest(),List.of(),"",ChatJson.write(Map.of("canonical",fresh.data())),false),Map.of(),List.of(),"Перенеси тренировку на 2026-09-17",context.conversationId());
            var move=tools.normalize(owner,UUID.randomUUID(),new ChatToolProposal("workout_update",ChatJson.write(Map.of("targetId",training.resource().key(),"date",date.minusDays(1),"exercises",exercises))),freshContext);
            var moved=tools.execute(owner,move);
            var moveOperation=new ChatToolOperation(UUID.randomUUID(),context.conversationId(),context.prepared().turnId(),0,0,move.tool(),"APPLIED",move,ChatJson.write(moved),null,Instant.now(),Instant.now(),null);
            var restored=tools.execute(owner,tools.undoPlan(owner,UUID.randomUUID(),moveOperation));
            assertThat(restored.resource().date()).isEqualTo(date);
            assertThat(workouts.day(owner,date).entries()).hasSize(1);
            assertThat(workouts.day(owner,date.minusDays(1)).entries()).isEmpty();
            assertThat(tools.normalize(owner,UUID.randomUUID(),new ChatToolProposal("workout_create",ChatJson.write(Map.of("date",LocalDate.now().plusDays(2),"title","План","exercises",exercises))),context).clarification()).contains("не наступила");
        } finally {jdbc.update("DELETE FROM users WHERE id=?",owner);}
    }
    @Test void modelReadPreviewConfirmationConflictAndLateAnswerAreFenced() {
        UUID epoch=UUID.randomUUID();String name="journal-loop-"+UUID.randomUUID();
        Long owner=jdbc.queryForObject("INSERT INTO users(username,email,password,lifecycle_epoch,time_zone) VALUES(?,?,'unused',?,'UTC') RETURNING id",Long.class,name,name+"@example.invalid",epoch);
        LocalDate date=LocalDate.of(2026,9,18);
        try {
            when(capability.capability()).thenReturn(new ChatCapabilityQuery.Capability("READY","LOCAL","fixture","stub"));
            var proposal=new ChatToolProposal("meal_create",ChatJson.write(Map.of("date",date,"title","Завтрак","lines",List.of(Map.of("name","Кофе","quantity",1,"unit","SERVING")))));
            when(model.step(anyString(),anyString(),anyList())).thenAnswer(call->{
                String input=call.getArgument(1);List<ChatToolDefinition> defs=call.getArgument(2);
                if(defs.isEmpty())return answer();
                if(!input.contains("readResults"))return new ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("read_journal","{\"category\":\"FOODS\"}")));
                return new ConversationModelPort.Result(null,1L,1L,List.of(proposal));
            });
            var conversation=conversations.create(owner,epoch,UUID.randomUUID());
            var scope=new ChatContextScope("PERIOD",date,date);
            var turn=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Запиши 2026-09-18 завтрак: кофе 1 порция",scope));run(turn);
            assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).status()).isEqualTo("WAITING_INPUT");
            assertThat(nutrition.day(owner,date).meals()).isEmpty();
            var confirm=new ChatToolOperationService.Continuation(UUID.randomUUID(),0,"CONFIRM",null);
            var resumed=operations.continueTurn(owner,epoch,conversation.id(),turn.id(),confirm);
            assertThat(operations.continueTurn(owner,epoch,conversation.id(),turn.id(),confirm).jobId()).isEqualTo(resumed.jobId());run(resumed);
            assertThat(conversations.get(owner,epoch,conversation.id(),turn.id()).status()).isEqualTo("COMPLETED");
            assertThat(nutrition.day(owner,date).meals()).hasSize(1);
            assertThat(nutrition.day(owner,date).totals().kcal().missingLines()).isOne();
            var meal=nutrition.day(owner,date).meals().getFirst();
            when(model.step(anyString(),anyString(),anyList())).thenAnswer(call->((List<?>)call.getArgument(2)).isEmpty()?answer():new ConversationModelPort.Result(null,1L,1L,List.of(new ChatToolProposal("meal_delete",ChatJson.write(Map.of("targetId",meal.id()))))));
            var deletion=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Удали завтрак 2026-09-18",scope));run(deletion);
            assertThat(conversations.get(owner,epoch,conversation.id(),deletion.id()).status()).isEqualTo("WAITING_INPUT");
            nutrition.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.UPDATE_MEAL,meal.id(),meal.version(),new MealDraft(date,"Исправлен в форме",null,meal.draft().lines()),null,null,null,null));
            run(operations.continueTurn(owner,epoch,conversation.id(),deletion.id(),new ChatToolOperationService.Continuation(UUID.randomUUID(),0,"CONFIRM",null)));
            assertThat(operations.operations(owner,deletion.id()).getFirst().errorCode()).isEqualTo("VERSION_CONFLICT");
            assertThat(nutrition.day(owner,date).meals()).hasSize(1);
            when(model.step(anyString(),anyString(),anyList())).thenAnswer(call->{nutrition.execute(owner,epoch,new NutritionJournal.Command(UUID.randomUUID(),NutritionJournal.Action.SET_COMPLETE,null,nutrition.day(owner,date).version(),null,null,date,true,null));return answer();});
            var reading=conversations.submit(owner,epoch,conversation.id(),new ConversationUseCase.Submission(UUID.randomUUID(),"Что было на завтрак?",scope));run(reading);
            assertThat(conversations.get(owner,epoch,conversation.id(),reading.id()).errorCode()).isEqualTo("CONTEXT_CHANGED");
        } finally {jdbc.update("DELETE FROM users WHERE id=?",owner);}
    }
    private void run(ChatTurn turn){executor.executeClaim(jobs.claimJob(turn.jobId(),"journal-fixture",Duration.ofSeconds(90)).orElseThrow());}
    private ConversationModelPort.Result answer(){return new ConversationModelPort.Result(ChatJson.write(new ChatAnswer(List.of(new ChatAnswer.Block("ANSWER","Результат показан в карточке.",List.of())),List.of())),1L,1L);}
}
