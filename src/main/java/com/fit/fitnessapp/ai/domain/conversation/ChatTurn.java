package com.fit.fitnessapp.ai.domain.conversation;
import java.time.Instant;
import java.util.*;
public record ChatTurn(UUID id,UUID conversationId,long ordinal,UUID clientRequestId,String requestFingerprint,
        String status,Long jobId,long executionGeneration,ChatContextScope context,String timeZone,String text,
        String answerJson,String manifestJson,List<UUID> historyTurnIds,String errorCode,Instant createdAt,
        Instant finishedAt,boolean redacted,boolean historyOmitted,int continuationVersion,String commandText,String pendingPrompt) {
    public boolean active() { return status.equals("QUEUED") || status.equals("RUNNING") || status.equals("WAITING_INPUT"); }
    public String effectiveCommand() { return commandText==null?text:commandText; }
}
