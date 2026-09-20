package com.fit.fitnessapp.ai.adapter.out;
import com.fit.fitnessapp.ai.application.port.out.ConversationModelPort;
import com.fit.fitnessapp.ai.domain.conversation.ChatException;
import com.fit.fitnessapp.ai.domain.conversation.ChatToolDefinition;
import com.fit.fitnessapp.ai.domain.conversation.ChatToolProposal;
import com.fit.fitnessapp.api.SensitiveAiEgressGuard;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import java.util.List;
public class SpringAiConversationAdapter implements ConversationModelPort {
    private final ChatModel model;
    private final SensitiveAiEgressGuard egress;
    public SpringAiConversationAdapter(ChatModel model,SensitiveAiEgressGuard egress){this.model=model;this.egress=egress;}
    public Result generate(String system,String input) {
        return step(system,input,List.of());
    }
    @Override public Result step(String system,String input,List<ChatToolDefinition> definitions) {
        egress.validateSensitiveEgress();
        try {
            var callbacks=definitions.stream().map(def->(ToolCallback)new ToolCallback(){
                public ToolDefinition getToolDefinition(){return ToolDefinition.builder().name(def.name()).description(def.description()).inputSchema(def.schema()).build();}
                public String call(String input){throw new IllegalStateException("Tools must execute through the durable application command boundary");}
            }).toList();
            var options=OpenAiChatOptions.builder().toolCallbacks(callbacks).toolChoice(callbacks.isEmpty()?"none":"auto").parallelToolCalls(false).build();
            var result=model.call(new Prompt(List.of(new SystemMessage(system),new UserMessage(input)),options));
            if(result==null || result.getResult()==null || result.getResult().getOutput()==null)throw new ChatException("MODEL_OUTPUT_INVALID");
            var usage=result.getMetadata().getUsage();
            return new Result(result.getResult().getOutput().getText(),usage==null || usage.getPromptTokens()==null?null:usage.getPromptTokens().longValue(),
                    usage==null || usage.getCompletionTokens()==null?null:usage.getCompletionTokens().longValue(),
                    result.getResult().getOutput().getToolCalls().stream().map(call->new ChatToolProposal(call.name(),call.arguments())).toList());
        } catch(ChatException e){throw e;}
        catch(RuntimeException e){throw new ChatException("MODEL_UNAVAILABLE");}
    }
}
