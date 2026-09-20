package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.application.port.out.*;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.job.*;
import com.fit.fitnessapp.knowledge.context.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.*;
@Service
public class ChatAnswerPublicationService {
    private final ConversationRepositoryPort conversations;
    private final ConversationExecutionPort execution;
    private final DurableJobUseCase jobs;
    private final ConversationContextService contexts;
    private final PersonalAnswerUsage usage;
    private final Clock clock;
    private final ChatToolOperationRepositoryPort operations;
    public ChatAnswerPublicationService(ConversationRepositoryPort conversations,ConversationExecutionPort execution,DurableJobUseCase jobs,
            ConversationContextService contexts,PersonalAnswerUsage usage,Clock clock,ChatToolOperationRepositoryPort operations){
        this.conversations=conversations;this.execution=execution;this.jobs=jobs;this.contexts=contexts;this.usage=usage;this.clock=clock;
        this.operations=operations;
    }
    public record Payload(UUID turnId,Long owner,UUID lifecycleEpoch) {}
    private Payload payload(DurableJobClaim claim){
        try {
            var value=ChatJson.read(claim.job().payloadJson(),Payload.class);
            if(value.turnId()==null || !Objects.equals(value.owner(),claim.job().userId()) || value.lifecycleEpoch()==null)throw new ChatException("INVALID_REQUEST");
            return value;
        } catch(RuntimeException e){throw new ChatException("INVALID_REQUEST");}
    }
    @Transactional public PreparedConversationContext begin(DurableJobClaim claim){
        var p=payload(claim);
        if(!conversations.lockOwner(p.owner(),p.lifecycleEpoch()) || !jobs.lockClaim(claim))return null;
        var turn=conversations.turn(p.owner(),p.turnId()).orElse(null);
        if(turn==null || !Objects.equals(turn.jobId(),claim.jobId()) || !Set.of("QUEUED","RUNNING").contains(turn.status()) || turn.redacted())return null;
        var prepared=contexts.prepare(p.owner(),turn);
        execution.running(p.owner(),turn.id(),claim.leaseGeneration(),ChatJson.write(prepared.manifest()),prepared.historyTurnIds(),prepared.historyOmitted(),clock.instant());
        return prepared;
    }
    @Transactional public boolean publish(DurableJobClaim claim,PreparedConversationContext prepared,ChatAnswer answer){
        Long owner=claim.job().userId();
        if(!conversations.lockOwner(owner,prepared.manifest().ownerEpoch()) || !jobs.lockClaim(claim))return false;
        var current=conversations.turn(owner,prepared.turnId()).orElse(null);
        if(current==null || !current.status().equals("RUNNING") || current.redacted()
                || current.executionGeneration()!=claim.leaseGeneration() || !Objects.equals(current.jobId(),claim.jobId()))return false;
        usage.validateAndRecord(owner,prepared.manifest(),Set.copyOf(answer.usedSourceAliases()),current.id());
        execution.complete(owner,current.id(),ChatJson.write(answer),clock.instant());
        if(!jobs.completeJob(claim))throw new ChatException("EXECUTION_LOST");
        return true;
    }
    @Transactional public void fail(DurableJobClaim claim,String code){
        var p=payload(claim);
        if(!conversations.lockOwner(p.owner(),p.lifecycleEpoch()) || !jobs.lockClaim(claim))return;
        var turn=conversations.turn(p.owner(),p.turnId()).orElse(null);
        if(turn!=null && Objects.equals(turn.jobId(),claim.jobId()) && Set.of("QUEUED","RUNNING").contains(turn.status())
                && (turn.executionGeneration()==0 || turn.executionGeneration()==claim.leaseGeneration())) {
            var actions=operations.list(p.owner(),turn.id());
            actions.stream().filter(op->Set.of("PROPOSED","APPROVED").contains(op.status())).forEach(op->operations.state(p.owner(),op.id(),"FAILED",code));
            if(actions.stream().anyMatch(op->Set.of("APPLIED","UNDONE").contains(op.status()))) {
                operations.explanationFailed(p.owner(),turn.id(),"EXPLANATION_UNAVAILABLE",clock.instant());
                if(!jobs.completeJob(claim))throw new ChatException("EXECUTION_LOST");
                return;
            }
            execution.fail(p.owner(),turn.id(),code,clock.instant());
        }
        jobs.failJob(claim,JobFailure.of(JobFailure.PROVIDER_UNAVAILABLE),false);
    }
}
