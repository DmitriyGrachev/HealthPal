package com.fit.fitnessapp.ai.domain.conversation;
import com.fit.fitnessapp.knowledge.context.PersonalAnswerManifest;
import java.util.*;
public record PreparedConversationContext(UUID turnId,PersonalAnswerManifest manifest,List<UUID> historyTurnIds,
        String system,String input,boolean historyOmitted) {
    public String serializedPrompt(){return system+"\n"+input;}
}
