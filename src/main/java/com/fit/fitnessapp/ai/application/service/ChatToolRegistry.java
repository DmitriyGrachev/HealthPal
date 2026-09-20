package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.application.port.out.ChatToolOperationRepositoryPort;
import com.fit.fitnessapp.ai.domain.conversation.*;
import org.springframework.stereotype.Component;
import java.util.*;
@Component
public class ChatToolRegistry {
    private final List<ChatDomainTools> domains;
    private final ChatToolOperationRepositoryPort operations;
    private final ChatCommandPolicy policy;
    public ChatToolRegistry(List<ChatDomainTools> domains,ChatToolOperationRepositoryPort operations,ChatCommandPolicy policy){this.domains=domains;this.operations=operations;this.policy=policy;}
    public ChatToolContext context(Long owner,PreparedConversationContext prepared,ChatTurn turn){
        var versions=new LinkedHashMap<String,Long>();
        var seed=new ChatToolContext(prepared,Map.of(),operations.recentUndoable(owner,turn.conversationId()),turn.effectiveCommand(),turn.conversationId());
        domains.forEach(domain->domain.captureVersions(owner,seed,versions));
        return new ChatToolContext(prepared,Map.copyOf(versions),seed.undoable(),seed.commandText(),seed.conversationId());
    }
    public List<ChatToolDefinition> definitions(String command){
        var result=new ArrayList<ChatToolDefinition>();
        result.add(ChatToolSchemas.definition("read_personal_context","Read the already prepared personal context for the selected period.",Map.of()));
        if(policy.permitsWrites(command))domains.forEach(domain->result.addAll(domain.definitions()));
        return List.copyOf(result);
    }
    public ChatToolPlan normalize(Long owner,UUID id,ChatToolProposal proposal,ChatToolContext context){return domain(proposal.name()).normalize(owner,id,proposal,context);}
    public ChatActionOutcome execute(Long owner,ChatToolPlan plan){return domain(plan.tool()).execute(owner,plan);}
    public ChatToolPlan undoPlan(Long owner,UUID id,ChatToolOperation original){return domain(original.tool()).undoPlan(owner,id,original);}
    private ChatDomainTools domain(String tool){
        return domains.stream().filter(d->d.definitions().stream().anyMatch(def->def.name().equals(tool))).findFirst().orElseThrow(()->new ChatException("TOOL_NOT_ALLOWED"));
    }
}
