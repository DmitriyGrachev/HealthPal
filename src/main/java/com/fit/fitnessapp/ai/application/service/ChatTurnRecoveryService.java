package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.application.port.out.ConversationExecutionPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
@Service
public class ChatTurnRecoveryService {
    private final ConversationExecutionPort execution;
    public ChatTurnRecoveryService(ConversationExecutionPort execution){this.execution=execution;}
    @Transactional public void recover(){execution.recover();}
}
