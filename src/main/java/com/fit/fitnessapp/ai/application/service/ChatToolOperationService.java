package com.fit.fitnessapp.ai.application.service;

import com.fit.fitnessapp.ai.application.port.out.*;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.api.ChatCapabilityQuery;
import com.fit.fitnessapp.job.*;
import com.fit.fitnessapp.knowledge.context.PersonalAnswerContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.*;

@Service
public class ChatToolOperationService {
    private final ConversationRepositoryPort conversations;
    private final ChatToolOperationRepositoryPort operations;
    private final DurableJobUseCase jobs;
    private final ChatToolRegistry registry;
    private final ChatCommandPolicy policy;
    private final PersonalAnswerContext context;
    private final ChatCapabilityQuery capability;
    private final Clock clock;
    public ChatToolOperationService(ConversationRepositoryPort conversations,ChatToolOperationRepositoryPort operations,DurableJobUseCase jobs,
            ChatToolRegistry registry,ChatCommandPolicy policy,PersonalAnswerContext context,ChatCapabilityQuery capability,Clock clock){
        this.conversations=conversations;this.operations=operations;this.jobs=jobs;this.registry=registry;this.policy=policy;this.context=context;this.capability=capability;this.clock=clock;
    }
    @Transactional(readOnly=true) public List<ChatToolOperation> operations(Long owner,UUID turn){return operations.list(owner,turn);}
    private ChatTurn fenced(DurableJobClaim claim){
        var p=ChatJson.read(claim.job().payloadJson(),ChatAnswerPublicationService.Payload.class);
        if(!Objects.equals(claim.job().userId(),p.owner()) || !conversations.lockOwner(p.owner(),p.lifecycleEpoch()) || !jobs.lockClaim(claim))throw new ChatException("EXECUTION_LOST");
        var turn=conversations.turn(p.owner(),p.turnId()).orElseThrow(()->new ChatException("NOT_FOUND"));
        if(!turn.status().equals("RUNNING") || turn.redacted() || !Objects.equals(turn.jobId(),claim.jobId()) || turn.executionGeneration()!=claim.leaseGeneration())throw new ChatException("EXECUTION_LOST");
        return turn;
    }
    @Transactional public void propose(DurableJobClaim claim,ChatToolContext prepared,List<ChatToolProposal> proposals){
        var turn=fenced(claim);Long owner=claim.job().userId();
        if(!prepared.prepared().turnId().equals(turn.id()) || !context.fresh(owner,prepared.prepared().manifest()))throw new ChatException("CONTEXT_CHANGED");
        if(!policy.permitsWrites(turn.effectiveCommand()))throw new ChatException("TOOL_NOT_ALLOWED");
        if(proposals.isEmpty() || proposals.size()>3)throw new ChatException("MODEL_TOOL_LIMIT");
        if(operations.list(owner,turn.id()).stream().anyMatch(op->op.revision()==turn.continuationVersion() && !op.status().equals("CANCELLED")))return;
        var planned=new ArrayList<ChatToolOperation>();boolean waiting=false;String question="Проверь изменения перед применением.";
        for(int i=0;i<proposals.size();i++){
            UUID id=stable("tool:"+turn.id()+":"+turn.continuationVersion()+":"+i);
            var plan=registry.normalize(owner,id,proposals.get(i),prepared);
            String decision=policy.decide(turn.effectiveCommand(),plan.tool(),plan.value(),plan.fromDate(),turn.context().scope(),proposals.size(),plan.clarification()!=null);
            waiting|=!decision.equals("AUTO") || plan.forcePreview();
            if(plan.clarification()!=null)question=plan.clarification();
            planned.add(new ChatToolOperation(id,turn.conversationId(),turn.id(),turn.continuationVersion(),i,plan.tool(),"PROPOSED",plan,null,null,clock.instant(),null,plan.undoOf()));
        }
        for(var op:planned){operations.insert(owner,op);if(waiting)operations.state(owner,op.id(),"WAITING_INPUT",null);}
        if(waiting){operations.waiting(owner,turn.id(),question);if(!jobs.completeJob(claim))throw new ChatException("EXECUTION_LOST");}
    }
    @Transactional public void failed(DurableJobClaim claim,UUID id,String code){
        var turn=fenced(claim);
        var op=operations.find(claim.job().userId(),id,true).orElseThrow(()->new ChatException("NOT_FOUND"));
        if(!op.turnId().equals(turn.id()))throw new ChatException("NOT_FOUND");
        if(Set.of("PROPOSED","APPROVED").contains(op.status()))operations.state(claim.job().userId(),id,"FAILED",code);
    }
    public record Continuation(UUID clientRequestId,int expectedRevision,String kind,String text) {}
    @Transactional public ChatTurn continueTurn(Long owner,UUID epoch,UUID conversation,UUID turnId,Continuation request){
        if(!conversations.lockOwner(owner,epoch))throw new ChatException("NOT_FOUND");
        var turn=conversations.turn(owner,turnId).filter(t->t.conversationId().equals(conversation)).orElseThrow(()->new ChatException("NOT_FOUND"));
        if(request==null || request.clientRequestId()==null || request.kind()==null || !Set.of("CONFIRM","CLARIFY").contains(request.kind()))throw new ChatException("INVALID_REQUEST");
        String text=request.text()==null?"":request.text().strip();
        if(text.length()>1000 || (request.kind().equals("CLARIFY") && text.isBlank()) || (request.kind().equals("CONFIRM") && !text.isEmpty()))throw new ChatException("INVALID_REQUEST");
        String fingerprint=ChatJson.hash(List.of(request.expectedRevision(),request.kind(),text));
        var prior=operations.continuation(owner,turnId,request.clientRequestId());
        if(prior.isPresent()){if(!prior.get().equals(fingerprint))throw new ChatException("REQUEST_ID_REUSED");return turn;}
        if(!turn.status().equals("WAITING_INPUT") || turn.redacted() || turn.continuationVersion()!=request.expectedRevision())throw new ChatException("CONTINUATION_CONFLICT");
        if(turn.continuationVersion()>=3 || turn.effectiveCommand().length()+text.length()+12>4000)throw new ChatException("CONTINUATION_LIMIT");
        if(!capability.capability().ready())throw new ChatException("CHAT_DISABLED");
        var pending=operations.list(owner,turnId).stream().filter(op->op.status().equals("WAITING_INPUT")).toList();
        if(pending.isEmpty() || (request.kind().equals("CONFIRM") && pending.stream().anyMatch(op->op.plan()==null || op.plan().clarification()!=null)))throw new ChatException("CLARIFICATION_REQUIRED");
        int next=turn.continuationVersion()+1;
        Long job=jobs.createJob("CHAT_TURN",owner,ChatJson.write(new ChatAnswerPublicationService.Payload(turnId,owner,epoch)),"chat-turn:"+owner+":"+turnId+":continue:"+next);
        operations.continueTurn(owner,turn,request.clientRequestId(),fingerprint,request.kind(),text,job,clock.instant());
        return conversations.turn(owner,turnId).orElseThrow();
    }
    @Transactional public ChatToolOperation undo(Long owner,UUID epoch,UUID conversation,UUID operationId,UUID requestId){
        if(requestId==null)throw new ChatException("INVALID_REQUEST");
        if(!conversations.lockOwner(owner,epoch))throw new ChatException("NOT_FOUND");
        UUID id=stable("undo:"+owner+":"+requestId);
        var replay=operations.find(owner,id,true);
        if(replay.isPresent()){
            if(!Objects.equals(replay.get().undoOf(),operationId) || !replay.get().conversationId().equals(conversation))throw new ChatException("REQUEST_ID_REUSED");
            return replay.get();
        }
        var original=operations.find(owner,operationId,true).filter(op->op.conversationId().equals(conversation)).orElseThrow(()->new ChatException("NOT_FOUND"));
        if(!original.status().equals("APPLIED") || original.outcomeJson()==null)throw new ChatException("UNDO_CONFLICT");
        var turn=conversations.turn(owner,original.turnId()).orElseThrow(()->new ChatException("NOT_FOUND"));
        if(turn.active())throw new ChatException("TURN_IN_PROGRESS");
        var plan=registry.undoPlan(owner,id,original);
        int ordinal=operations.list(owner,turn.id()).stream().filter(op->op.revision()==turn.continuationVersion()).mapToInt(ChatToolOperation::ordinal).max().orElse(-1)+1;
        var op=new ChatToolOperation(id,conversation,turn.id(),turn.continuationVersion(),ordinal,plan.tool(),"PROPOSED",plan,null,null,clock.instant(),null,original.id());
        operations.insert(owner,op);
        operations.applied(owner,id,registry.execute(owner,plan),clock.instant());
        operations.state(owner,original.id(),"UNDONE",null);
        return operations.find(owner,id,false).orElseThrow();
    }
    private UUID stable(String value){return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));}
}
