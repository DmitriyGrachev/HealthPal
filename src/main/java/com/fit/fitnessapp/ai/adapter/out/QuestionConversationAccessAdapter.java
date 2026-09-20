package com.fit.fitnessapp.ai.adapter.out;
import com.fit.fitnessapp.experiment.api.QuestionConversationAccess;
import com.fit.fitnessapp.ai.application.port.out.ConversationRepositoryPort;
import org.springframework.stereotype.Component;
import java.util.UUID;
@Component
public class QuestionConversationAccessAdapter implements QuestionConversationAccess {
    private final ConversationRepositoryPort conversations;
    public QuestionConversationAccessAdapter(ConversationRepositoryPort conversations){this.conversations=conversations;}
    public boolean owned(Long owner,UUID conversation){return conversations.conversation(owner,conversation).isPresent();}
}
