package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.AiExecutionGuard;
import com.fit.fitnessapp.ai.application.port.out.*;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.ai.exception.*;
import com.fit.fitnessapp.job.*;
import com.fit.fitnessapp.knowledge.context.PersonalContextFailure;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalFailure;
import org.springframework.stereotype.Component;
import java.util.stream.Collectors;
import java.util.*;
import java.nio.charset.StandardCharsets;
@Component
public class ChatTurnExecutor implements DurableJobExecutor {
    private final ChatAnswerPublicationService publication;
    private final ConversationModelPort model;
    private final AiExecutionGuard guard;
    private final ChatAnswerValidator validator;
    private final ChatTurnRecoveryService recovery;
    private final DurableJobUseCase jobs;
    private final ConversationRepositoryPort conversations;
    private final ChatToolRegistry registry;
    private final ChatToolOperationService tools;
    private final ChatToolExecutionService actions;
    private static final org.slf4j.Logger LOG=org.slf4j.LoggerFactory.getLogger(ChatTurnExecutor.class);
    public ChatTurnExecutor(ChatAnswerPublicationService publication,ConversationModelPort model,AiExecutionGuard guard,
            ChatAnswerValidator validator,ChatTurnRecoveryService recovery,DurableJobUseCase jobs,ConversationRepositoryPort conversations,
            ChatToolRegistry registry,ChatToolOperationService tools,ChatToolExecutionService actions){
        this.publication=publication;this.model=model;this.guard=guard;this.validator=validator;this.recovery=recovery;this.jobs=jobs;
        this.conversations=conversations;this.registry=registry;this.tools=tools;this.actions=actions;
    }
    public boolean supports(String type){return "CHAT_TURN".equals(type);}
    public void execute(DurableJobDto job){throw new IllegalStateException("Chat requires a lease fence");}
    @Override public void afterRecovery(){recovery.recover();}
    @Override public void executeClaim(DurableJobClaim claim){
        try {
            var prepared=publication.begin(claim);
            if(prepared==null){jobs.completeJob(claim);return;}
            Long owner=claim.job().userId();
            var turn=conversations.turn(owner,prepared.turnId()).orElseThrow(()->new ChatException("NOT_FOUND"));
            var existing=tools.operations(owner,turn.id()).stream().filter(op->op.revision()==turn.continuationVersion() && !op.status().equals("CANCELLED")).toList();
            ConversationModelPort.Result result=null;
            if(existing.isEmpty()) {
                var context=registry.context(owner,prepared,turn);
                var definitions=registry.definitions(turn.effectiveCommand());
                String input=withExtra(prepared,"availableUndo",context.undoable().stream().map(op->Map.of("operationId",op.id(),"tool",op.tool())).toList());
                result=call(owner,prepared,input,definitions);
                var reads=new ArrayList<Object>();
                for(int step=0;result.toolCalls().stream().anyMatch(p->registry.isRead(p.name()));step++){
                    if(step>=2 || result.toolCalls().size()!=1)throw new ChatException("MODEL_TOOL_LIMIT");
                    var read=result.toolCalls().getFirst();requireAllowed(read,definitions);reads.add(registry.read(read,context));
                    definitions=registry.afterRead(read,definitions,turn.effectiveCommand()).stream().filter(d->!d.name().equals(read.name())).toList();
                    result=call(owner,prepared,withExtra(prepared,"readResults",reads),definitions);
                }
                if(!result.toolCalls().isEmpty()) {
                    for(var proposal:result.toolCalls())requireAllowed(proposal,definitions);
                    tools.propose(claim,context,result.toolCalls());
                    if(conversations.turn(owner,turn.id()).orElseThrow().status().equals("WAITING_INPUT"))return;
                    existing=tools.operations(owner,turn.id()).stream().filter(op->op.revision()==turn.continuationVersion() && !op.status().equals("CANCELLED")).toList();
                }
            }
            if(!existing.isEmpty()) {
                for(var operation:existing) {
                    if(!Set.of("PROPOSED","APPROVED").contains(operation.status()))continue;
                    try {actions.execute(claim,operation.id());}
                    catch(RuntimeException failure){tools.failed(claim,operation.id(),errorCode(failure));}
                }
                prepared=publication.begin(claim);
                if(prepared==null)return;
                var receipts=tools.operations(owner,turn.id()).stream().filter(op->op.revision()==turn.continuationVersion()).map(op->{
                    var receipt=new LinkedHashMap<String,Object>();receipt.put("status",op.status());receipt.put("tool",op.tool());
                    receipt.put("outcome",op.outcomeJson()==null?null:ChatJson.read(op.outcomeJson(),ChatActionOutcome.class));receipt.put("errorCode",op.errorCode());return receipt;
                }).toList();
                result=call(owner,prepared,withExtra(prepared,"operationResults",receipts),List.of());
                if(!result.toolCalls().isEmpty())throw new ChatException("MODEL_TOOL_LIMIT");
            }
            if(result==null)throw new ChatException("MODEL_OUTPUT_INVALID");
            var allowed=prepared.manifest().sources().stream().map(s->s.alias()).collect(Collectors.toSet());
            var answer=validator.validate(result.json(),allowed);
            if(!publication.publish(claim,prepared,answer))jobs.completeJob(claim);
        } catch(RuntimeException failure){
            publication.fail(claim,errorCode(failure));
        }
    }
    private static void requireAllowed(ChatToolProposal proposal,List<ChatToolDefinition> definitions){
        if(definitions.stream().noneMatch(d->d.name().equals(proposal.name())))throw new ChatException("TOOL_NOT_ALLOWED");
    }
    private ConversationModelPort.Result call(Long owner,PreparedConversationContext prepared,String input,List<ChatToolDefinition> definitions) {
        String measured=prepared.system()+input+ChatJson.write(definitions);
        if(measured.getBytes(StandardCharsets.UTF_8).length>32000)throw new ChatException("CONTEXT_TOO_LARGE");
        var result=guard.execute(owner,measured,1,()->model.step(prepared.system(),input,definitions));
        LOG.info("Chat provider completed turn={} inputTokens={} outputTokens={}",prepared.turnId(),result.inputTokens(),result.outputTokens());
        return result;
    }
    private String withExtra(PreparedConversationContext prepared,String name,Object value) {
        var input=(tools.jackson.databind.node.ObjectNode)ChatJson.MAPPER.readTree(prepared.input());
        input.set(name,ChatJson.MAPPER.valueToTree(value));return input.toString();
    }
    static String errorCode(RuntimeException failure) {
        return failure instanceof ChatException e?e.code():failure instanceof PersonalContextFailure e?e.code():failure instanceof PersonalGoalFailure e?e.code():failure instanceof com.fit.fitnessapp.experiment.api.PersonalQuestionFailure e?e.code():
                failure instanceof AiBudgetExceededException?"AI_BUDGET_EXCEEDED":failure instanceof AiTimeoutException?"MODEL_TIMEOUT":
                failure instanceof AiBulkheadFullException?"MODEL_BUSY":failure instanceof AiEgressDeniedException?"EXTERNAL_PROCESSING_DISABLED":"MODEL_UNAVAILABLE";
    }
}
