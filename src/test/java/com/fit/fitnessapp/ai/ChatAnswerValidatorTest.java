package com.fit.fitnessapp.ai;
import com.fit.fitnessapp.ai.application.service.ChatAnswerValidator;
import org.junit.jupiter.api.Test;
import java.util.Set;
import static org.assertj.core.api.Assertions.*;
class ChatAnswerValidatorTest {
    @Test void onlyBoundedStructuredAnswersWithProvidedSourcesAreAccepted() {
        var validator=new ChatAnswerValidator();
        String valid="""
            {"blocks":[{"kind":"ANSWER","text":"Два окна","sourceAliases":["F1"]}],"usedSourceAliases":["F1"]}
            """;
        assertThat(validator.validate(valid,Set.of("F1")).blocks()).hasSize(1);
        for(String invalid:new String[]{valid.replace("F1","FOREIGN"),valid.replace("ANSWER","TOOL"),
                valid.replace("Два окна","x".repeat(8001)),valid.replace("\"blocks\":","\"execute\":true,\"blocks\":"),
                valid.replace("\"kind\":\"ANSWER\"","\"kind\":\"TOOL\",\"kind\":\"ANSWER\""),"not json"})
            assertThatThrownBy(()->validator.validate(invalid,Set.of("F1"))).hasMessage("MODEL_OUTPUT_INVALID");
    }
}
