package com.fit.fitnessapp.ai.application.port.in;
import com.fit.fitnessapp.ai.domain.conversation.*;
import java.time.Instant;
import java.util.*;
public interface ConversationUseCase {
    record Submission(UUID clientRequestId,String text,ChatContextScope context) {}
    Conversation create(Long owner,UUID epoch,UUID id);
    List<Conversation> list(Long owner,UUID epoch,boolean archived,Instant before,UUID beforeId,int limit);
    void archive(Long owner,UUID epoch,UUID conversation,boolean archived);
    void delete(Long owner,UUID epoch,UUID conversation);
    ChatTurn submit(Long owner,UUID epoch,UUID conversation,Submission request);
    ChatTurn get(Long owner,UUID epoch,UUID conversation,UUID turn);
    Optional<ChatTurn> findByRequest(Long owner,UUID epoch,UUID conversation,UUID request);
    List<ChatTurn> history(Long owner,UUID epoch,UUID conversation,Long beforeOrdinal,int limit);
    ChatTurn cancel(Long owner,UUID epoch,UUID conversation,UUID turn);
}
