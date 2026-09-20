package com.fit.fitnessapp.ai.domain.conversation;
import java.time.Instant;
import java.util.UUID;
public record Conversation(UUID id,String title,Instant archivedAt,Instant createdAt,Instant updatedAt) {}
