package com.fit.fitnessapp.support;
import com.fit.fitnessapp.ai.*;
import com.fit.fitnessapp.ai.adapter.in.web.*;
import com.fit.fitnessapp.ai.adapter.out.persistence.*;
import com.fit.fitnessapp.ai.application.port.out.ConversationModelPort;
import com.fit.fitnessapp.ai.application.service.*;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.api.ChatCapabilityQuery;
import com.fit.fitnessapp.job.application.service.*;
import com.fit.fitnessapp.knowledge.adapter.out.persistence.KnowledgeClaimJdbcRepositoryAdapter;
import com.fit.fitnessapp.knowledge.application.service.*;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;
import java.util.*;
@Configuration(proxyBeanMethods=false) @org.springframework.boot.test.context.TestComponent @EnableScheduling
@Import({ConversationController.class,ConversationExceptionHandler.class,ConversationPresentationService.class,
        ConversationService.class,ConversationJdbcAdapter.class,ConversationExecutionJdbcAdapter.class,
        ConversationContextService.class,ChatAnswerPublicationService.class,ChatAnswerValidator.class,
        ChatToolOperationJdbcAdapter.class,ChatToolOperationService.class,ChatToolExecutionService.class,
        ChatToolRegistry.class,ChatCommandPolicy.class,PersonalChatTools.class,GoalChatTools.class,QuestionChatTools.class,ReviewChatTools.class,
        ChatTurnExecutor.class,ChatTurnRecoveryService.class,ConversationSourceChangeListener.class,
        ConversationUserDataLifecycleParticipant.class,PersonalAnswerContextService.class,PersonalAnswerUsageService.class,
        ClaimUsageRecordingService.class,KnowledgeMetrics.class,KnowledgeClaimJdbcRepositoryAdapter.class,
        AiExecutionGuard.class,AiBudgetService.class,DurableJobService.class,DurableJobWorker.class,DurableJobLeaseHeartbeat.class})
public class NativeConversationConfiguration {
    @Bean AiProperties fixtureAiProperties(){return new AiProperties("openrouter",null,Map.of(),"test","test",null,false,false);}
    @Bean ChatCapabilityQuery fixtureChatCapability(){return ()->new ChatCapabilityQuery.Capability("READY","CLOUD","fixture","stub");}
    @Bean ConversationModelPort fixtureConversationModel(){
        return new ConversationModelPort(){
          public Result step(String system,String input,List<ChatToolDefinition> tools){
            var data=ChatJson.MAPPER.readTree(input);String message=data.path("currentMessage").asString();
            if(!tools.isEmpty() && message.startsWith("Запомни: вечером"))return new Result(null,1L,1L,List.of(new ChatToolProposal("personal_create","{\"key\":\"schedule.training\",\"value\":\"вечером\"}")));
            if(!tools.isEmpty() && message.equals("Исправь время тренировок на утро"))return new Result(null,1L,1L,List.of(new ChatToolProposal("personal_correct","{\"sourceAlias\":\"F1\",\"value\":\"Утром\"}")));
            return generate(system,input);
          }
          public Result generate(String system,String input){
            var canonical=ChatJson.MAPPER.readTree(input).path("canonical");
            var selected=canonical.isEmpty()?null:canonical.get(0);
            String value=selected==null?"Пока не хватает личных сведений.":selected.path("value").asString(selected.path("name").asString(selected.path("title").asString()));
            var aliases=selected==null?List.<String>of():List.of(selected.path("alias").asString());
            return new ConversationModelPort.Result(ChatJson.write(new ChatAnswer(List.of(new ChatAnswer.Block("ANSWER","Учитываю: "+value,aliases)),aliases)),30L,20L);
          }
        };
    }
}
