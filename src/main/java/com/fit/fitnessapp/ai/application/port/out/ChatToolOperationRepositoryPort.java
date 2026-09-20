package com.fit.fitnessapp.ai.application.port.out;
import com.fit.fitnessapp.ai.domain.conversation.*;
import java.time.Instant;
import java.util.*;
public interface ChatToolOperationRepositoryPort {
    List<String> clarifications(Long owner,UUID turn);
    List<ChatToolOperation> list(Long owner,UUID turn);
    List<ChatToolOperation> recentUndoable(Long owner,UUID conversation);
    Optional<ChatToolOperation> find(Long owner,UUID id,boolean lock);
    void insert(Long owner,ChatToolOperation operation);
    void state(Long owner,UUID id,String status,String error);
    void applied(Long owner,UUID id,ChatActionOutcome outcome,Instant now);
    void waiting(Long owner,UUID turn,String prompt);
    Optional<String> continuation(Long owner,UUID turn,UUID request);
    void continueTurn(Long owner,ChatTurn turn,UUID request,String fingerprint,String kind,String text,Long job,Instant now);
    void explanationFailed(Long owner,UUID turn,String code,Instant now);
    void redact(Long owner,UUID entry);
}
