package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.application.port.in.ConversationUseCase;
import com.fit.fitnessapp.ai.application.port.out.ConversationRepositoryPort;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.api.ChatCapabilityQuery;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.job.DurableJobUseCase;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@Service
public class ConversationService implements ConversationUseCase {
    private final ConversationRepositoryPort repository;
    private final OwnerContextQuery owners;
    private final DurableJobUseCase jobs;
    private final ChatCapabilityQuery capabilities;
    private final Clock clock;
    public ConversationService(ConversationRepositoryPort repository,OwnerContextQuery owners,
            DurableJobUseCase jobs,ChatCapabilityQuery capabilities,Clock clock) {
        this.repository=repository;this.owners=owners;this.jobs=jobs;this.capabilities=capabilities;this.clock=clock;
    }
    private void identity(Long owner,UUID epoch,boolean lock) {
        if(owner==null || epoch==null || (lock && !repository.lockOwner(owner,epoch))
                || !owners.read(owner).lifecycleEpoch().equals(epoch)) throw new ChatException("NOT_FOUND");
    }
    private Conversation owned(Long owner,UUID id) { return repository.conversation(owner,id).orElseThrow(()->new ChatException("NOT_FOUND")); }
    @Override @Transactional public Conversation create(Long owner,UUID epoch,UUID id) {
        identity(owner,epoch,true);if(id==null)throw new ChatException("INVALID_REQUEST");
        repository.create(owner,epoch,id,clock.instant());return owned(owner,id);
    }
    @Override @Transactional(readOnly=true) public List<Conversation> list(Long owner,UUID epoch,boolean archived,Instant before,UUID beforeId,int limit) {
        identity(owner,epoch,false);if((before==null)!=(beforeId==null))throw new ChatException("INVALID_CURSOR");
        return repository.conversations(owner,archived,before,beforeId,Math.max(1,Math.min(50,limit)));
    }
    @Override @Transactional public void archive(Long owner,UUID epoch,UUID id,boolean archived) {
        identity(owner,epoch,true);owned(owner,id);
        if(archived && repository.active(owner,id).isPresent())throw new ChatException("TURN_IN_PROGRESS");
        repository.archive(owner,id,archived,clock.instant());
    }
    @Override @Transactional public void delete(Long owner,UUID epoch,UUID id) {
        identity(owner,epoch,true);repository.delete(owner,id);
    }
    @Override @Transactional public ChatTurn submit(Long owner,UUID epoch,UUID conversation,Submission request) {
        identity(owner,epoch,true);var c=owned(owner,conversation);
        if(request==null || request.clientRequestId()==null || request.context()==null || request.text()==null)
            throw new ChatException("INVALID_REQUEST");
        String text=request.text().replace("\r\n","\n").strip();
        if(text.isBlank() || text.codePointCount(0,text.length())>4000 || text.getBytes(StandardCharsets.UTF_8).length>16000)
            throw new ChatException("INVALID_REQUEST");
        String fingerprint=ChatJson.hash(List.of(text,request.context()));
        var replay=repository.byRequest(owner,conversation,request.clientRequestId());
        if(replay.isPresent()) {
            if(!fingerprint.equals(replay.get().requestFingerprint()))throw new ChatException("REQUEST_ID_REUSED");
            return replay.get();
        }
        if(c.archivedAt()!=null)throw new ChatException("CONVERSATION_ARCHIVED");
        if(repository.active(owner,conversation).isPresent())throw new ChatException("TURN_IN_PROGRESS");
        var capability=capabilities.capability();
        if(!capability.ready())throw new ChatException("MISCONFIGURED".equals(capability.state())?"CHAT_CONFIG_INVALID":"CHAT_DISABLED");
        var ownerInfo=owners.read(owner);
        if(request.context().toDate()!=null && request.context().toDate().isAfter(LocalDate.now(clock.withZone(ZoneId.of(ownerInfo.timeZone())))))
            throw new ChatException("INVALID_CONTEXT");
        var turn=repository.insert(owner,conversation,request.clientRequestId(),fingerprint,text,request.context(),ownerInfo.timeZone(),clock.instant());
        Long job=jobs.createJob("CHAT_TURN",owner,ChatJson.write(Map.of("turnId",turn.id(),"owner",owner,"lifecycleEpoch",epoch)),
                "chat-turn:"+owner+":"+turn.id());
        repository.linkJob(owner,turn.id(),job);return repository.turn(owner,turn.id()).orElseThrow();
    }
    @Override @Transactional(readOnly=true) public ChatTurn get(Long owner,UUID epoch,UUID conversation,UUID turn) {
        identity(owner,epoch,false);owned(owner,conversation);
        return repository.turn(owner,turn).filter(t->t.conversationId().equals(conversation)).orElseThrow(()->new ChatException("NOT_FOUND"));
    }
    @Override @Transactional(readOnly=true) public Optional<ChatTurn> findByRequest(Long owner,UUID epoch,UUID conversation,UUID request) {
        identity(owner,epoch,false);owned(owner,conversation);return repository.byRequest(owner,conversation,request);
    }
    @Override @Transactional(readOnly=true) public List<ChatTurn> history(Long owner,UUID epoch,UUID conversation,Long before,int limit) {
        identity(owner,epoch,false);owned(owner,conversation);return repository.history(owner,conversation,before,Math.max(1,Math.min(50,limit)));
    }
    @Override @Transactional public ChatTurn cancel(Long owner,UUID epoch,UUID conversation,UUID turn) {
        identity(owner,epoch,true);var current=get(owner,epoch,conversation,turn);
        if(current.active())repository.cancel(owner,turn,clock.instant());
        return repository.turn(owner,turn).orElseThrow();
    }
}
