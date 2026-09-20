package com.fit.fitnessapp.ai.application.port.out;
import com.fit.fitnessapp.ai.domain.conversation.*;
import java.time.Instant;
import java.util.*;
public interface ConversationRepositoryPort {
    boolean lockOwner(Long owner,UUID epoch);
    Optional<Conversation> conversation(Long owner,UUID id);
    void create(Long owner,UUID epoch,UUID id,Instant now);
    List<Conversation> conversations(Long owner,boolean archived,Instant before,UUID beforeId,int limit);
    void archive(Long owner,UUID id,boolean archive,Instant now);
    void delete(Long owner,UUID id);
    Optional<ChatTurn> turn(Long owner,UUID id);
    Optional<ChatTurn> byRequest(Long owner,UUID conversation,UUID request);
    List<ChatTurn> history(Long owner,UUID conversation,Long before,int limit);
    Optional<ChatTurn> active(Long owner,UUID conversation);
    ChatTurn insert(Long owner,UUID conversation,UUID request,String fingerprint,String text,ChatContextScope scope,String zone,Instant now);
    void linkJob(Long owner,UUID turn,Long job);
    void cancel(Long owner,UUID turn,Instant now);
}
