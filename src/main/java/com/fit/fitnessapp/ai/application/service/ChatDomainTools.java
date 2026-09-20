package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.domain.conversation.*;
import java.util.*;
/** Implementations adapt a small, named set of tools to public domain use cases. */
public interface ChatDomainTools {
    List<ChatToolDefinition> definitions();
    void captureVersions(Long owner,ChatToolContext context,Map<String,Long> versions);
    ChatToolPlan normalize(Long owner,UUID operationId,ChatToolProposal proposal,ChatToolContext context);
    ChatActionOutcome execute(Long owner,ChatToolPlan plan);
    ChatToolPlan undoPlan(Long owner,UUID operationId,ChatToolOperation original);
}
