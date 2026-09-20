package com.fit.fitnessapp.ai.adapter.out;
import com.fit.fitnessapp.ai.application.port.out.ConversationModelPort;
import com.fit.fitnessapp.ai.domain.conversation.ChatException;
public class DisabledConversationModelAdapter implements ConversationModelPort {
    public Result generate(String system,String input){throw new ChatException("CHAT_DISABLED");}
}
