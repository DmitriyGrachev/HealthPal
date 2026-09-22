package com.fit.fitnessapp.ai;
import com.fit.fitnessapp.ai.application.service.*;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.knowledge.context.PersonalAnswerManifest;
import com.fit.fitnessapp.nutrition.NutritionJournal;
import com.fit.fitnessapp.workout.WorkoutJournal;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.mock;
import static org.assertj.core.api.Assertions.assertThat;
class JournalChatClarificationTest {
    @Test void missingPortionsAndRepetitionsAskInsteadOfInventingValuesOrFailing() {
        var service=new JournalChatTools(mock(NutritionJournal.class),mock(WorkoutJournal.class),Clock.fixed(Instant.parse("2026-09-22T12:00:00Z"),ZoneOffset.UTC),new ChatCommandPolicy());
        var manifest=new PersonalAnswerManifest("NOW",null,null,"UTC",UUID.randomUUID(),3,16000,"test",List.of(),List.of(),null,false);
        var context=new ChatToolContext(new PreparedConversationContext(UUID.randomUUID(),manifest,List.of(),"","{\"canonical\":[]}",false),Map.of(),List.of(),"Запиши сегодня завтрак",UUID.randomUUID());
        assertThat(service.normalize(1L,UUID.randomUUID(),new ChatToolProposal("meal_create","{\"title\":\"Завтрак\",\"lines\":[{\"name\":\"Кофе\"}]}"),context).clarification()).contains("количество");
        assertThat(service.normalize(1L,UUID.randomUUID(),new ChatToolProposal("workout_create","{\"title\":\"Тренировка\",\"exercises\":[{\"name\":\"Жим\",\"sets\":[{}]}]}"),context).clarification()).contains("повторы");
    }
}
