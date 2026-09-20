package com.fit.fitnessapp.ai.application.port.out;
import com.fit.fitnessapp.ai.domain.conversation.*;
import java.util.List;
public interface ConversationModelPort {
    record Result(String json,Long inputTokens,Long outputTokens,List<ChatToolProposal> toolCalls) {
        public Result(String json,Long inputTokens,Long outputTokens) { this(json,inputTokens,outputTokens,List.of()); }
        public Result { toolCalls=toolCalls==null?List.of():List.copyOf(toolCalls); }
    }
    Result generate(String system,String input);
    default Result step(String system,String input,List<ChatToolDefinition> tools) { return generate(system,input); }
}
