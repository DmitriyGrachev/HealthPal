package com.fit.fitnessapp.ai.application.service;

import com.fit.fitnessapp.ai.application.port.out.*;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.job.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.*;

@Service
public class ChatToolExecutionService {
    private final ConversationRepositoryPort conversations;
    private final ChatToolOperationRepositoryPort operations;
    private final DurableJobUseCase jobs;
    private final ChatToolRegistry registry;
    private final Clock clock;
    public ChatToolExecutionService(ConversationRepositoryPort conversations,ChatToolOperationRepositoryPort operations,DurableJobUseCase jobs,ChatToolRegistry registry,Clock clock){
        this.conversations=conversations;this.operations=operations;this.jobs=jobs;this.registry=registry;this.clock=clock;
    }
    @Transactional public ChatToolOperation execute(DurableJobClaim claim,UUID id){
        var payload=ChatJson.read(claim.job().payloadJson(),ChatAnswerPublicationService.Payload.class);
        Long owner=claim.job().userId();
        if(!Objects.equals(owner,payload.owner()) || !conversations.lockOwner(owner,payload.lifecycleEpoch()) || !jobs.lockClaim(claim))throw new ChatException("EXECUTION_LOST");
        var turn=conversations.turn(owner,payload.turnId()).orElseThrow(()->new ChatException("NOT_FOUND"));
        if(!turn.status().equals("RUNNING") || turn.redacted() || !Objects.equals(turn.jobId(),claim.jobId()) || turn.executionGeneration()!=claim.leaseGeneration())throw new ChatException("EXECUTION_LOST");
        var op=operations.find(owner,id,true).filter(value->value.turnId().equals(turn.id())).orElseThrow(()->new ChatException("NOT_FOUND"));
        if(op.status().equals("APPLIED") || op.status().equals("UNDONE"))return op;
        if(!Set.of("PROPOSED","APPROVED").contains(op.status()) || op.revision()!=turn.continuationVersion() || op.plan()==null)throw new ChatException("OPERATION_NOT_READY");
        if(op.undoOf()!=null && operations.find(owner,op.undoOf(),true).filter(original->original.status().equals("APPLIED")).isEmpty())throw new ChatException("UNDO_CONFLICT");
        var outcome=registry.execute(owner,op.plan());
        operations.applied(owner,id,outcome,clock.instant());
        if(op.plan().undoOf()!=null)operations.state(owner,op.plan().undoOf(),"UNDONE",null);
        return operations.find(owner,id,false).orElseThrow();
    }
}
