package com.fit.fitnessapp.ai.domain.conversation;
import java.time.Instant;
import java.util.UUID;
public record ChatToolOperation(UUID id,UUID conversationId,UUID turnId,int revision,int ordinal,String tool,String status,
        ChatToolPlan plan,String outcomeJson,String errorCode,Instant createdAt,Instant committedAt,UUID undoOf) {}
