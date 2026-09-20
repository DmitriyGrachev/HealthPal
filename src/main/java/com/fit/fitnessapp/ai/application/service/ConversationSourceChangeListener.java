package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.application.port.out.ConversationExecutionPort;
import com.fit.fitnessapp.ai.application.port.out.ChatToolOperationRepositoryPort;
import com.fit.fitnessapp.knowledge.api.PersonalContextChangedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
@Component
public class ConversationSourceChangeListener {
    private final ConversationExecutionPort execution;
    private final ChatToolOperationRepositoryPort operations;
    public ConversationSourceChangeListener(ConversationExecutionPort execution,ChatToolOperationRepositoryPort operations){this.execution=execution;this.operations=operations;}
    @EventListener @Transactional(propagation=Propagation.MANDATORY)
    public void changed(PersonalContextChangedEvent event){
        if(event.action().equals("FORGET")){
            execution.forget(event.userId(),event.entryId(),event.occurredAt());
            operations.redact(event.userId(),event.entryId());
        }
    }
}
