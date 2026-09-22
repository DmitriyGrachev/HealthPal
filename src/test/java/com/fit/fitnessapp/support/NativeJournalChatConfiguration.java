package com.fit.fitnessapp.support;

import com.fit.fitnessapp.ai.application.port.out.ConversationModelPort;
import com.fit.fitnessapp.ai.application.service.ChatTurnExecutor;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.api.ChatCapabilityQuery;
import com.fit.fitnessapp.job.DurableJobUseCase;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.*;
import org.springframework.boot.test.context.TestComponent;
import java.time.Duration;
import java.util.*;

/** Explicitly imported only by the marked disposable browser fixture. No network model. */
@Configuration(proxyBeanMethods=false) @TestComponent @EnableScheduling
public class NativeJournalChatConfiguration {
    @Bean @Primary ChatCapabilityQuery journalFixtureCapability(){return ()->new ChatCapabilityQuery.Capability("READY","LOCAL","fixture","scripted");}
    @Bean @Primary ConversationModelPort journalFixtureModel(){
        return new ConversationModelPort(){
            public Result generate(String system,String input){return new Result(ChatJson.write(new ChatAnswer(List.of(new ChatAnswer.Block("ANSWER","Результат показан в карточке.",List.of())),List.of())),1L,1L);}
            public Result step(String system,String input,List<ChatToolDefinition> definitions){
                var data=ChatJson.MAPPER.readTree(input);String text=data.path("currentMessage").asString();
                if(definitions.isEmpty())return generate(system,input);
                if(text.startsWith("Запиши 2026-09-16 завтрак: кофе"))return new Result(null,1L,1L,List.of(new ChatToolProposal("meal_create",text.contains("1 порция")?"{\"date\":\"2026-09-16\",\"title\":\"Завтрак из чата\",\"lines\":[{\"name\":\"Кофе\",\"quantity\":1,\"unit\":\"SERVING\"}]}":"{\"date\":\"2026-09-16\",\"title\":\"Завтрак из чата\",\"lines\":[{\"name\":\"Кофе\"}]}")));
                if(text.equals("Запиши 2026-09-16 тренировку: жим 8 повторов, вес не знаю"))return new Result(null,1L,1L,List.of(new ChatToolProposal("workout_create","{\"date\":\"2026-09-16\",\"title\":\"Тренировка из чата\",\"exercises\":[{\"name\":\"Жим\",\"sets\":[{\"reps\":8}]}]}")));
                return generate(system,input);
            }
        };
    }
    @Bean FixtureWorker journalFixtureWorker(DurableJobUseCase jobs,ChatTurnExecutor executor){return new FixtureWorker(jobs,executor);}
    record FixtureWorker(DurableJobUseCase jobs,ChatTurnExecutor executor){
        @Scheduled(fixedDelay=200) public void run(){jobs.claimNext("journal-browser-fixture",Duration.ofSeconds(90),Set.of("CHAT_TURN")).ifPresent(executor::executeClaim);}
    }
}
