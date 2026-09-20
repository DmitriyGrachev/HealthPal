package com.fit.fitnessapp.ai.domain.conversation;
import java.util.*;
public record ChatToolContext(PreparedConversationContext prepared,Map<String,Long> versions,List<ChatToolOperation> undoable,String commandText,UUID conversationId) {}
