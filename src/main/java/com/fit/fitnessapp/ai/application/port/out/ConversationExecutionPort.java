package com.fit.fitnessapp.ai.application.port.out;
import java.time.Instant;
import java.util.*;
public interface ConversationExecutionPort {
    void running(Long owner,UUID turn,long generation,String manifest,List<UUID> history,boolean historyOmitted,Instant now);
    void complete(Long owner,UUID turn,String answer,Instant now);
    void fail(Long owner,UUID turn,String code,Instant now);
    void recover();
    void forget(Long owner,UUID entry,Instant now);
}
