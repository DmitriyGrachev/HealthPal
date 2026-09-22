package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.ai.application.port.out.ChatToolOperationRepositoryPort;
import com.fit.fitnessapp.knowledge.context.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
@Service
public class ConversationPresentationService {
    private final PersonalAnswerContext contexts;
    private final ChatToolOperationRepositoryPort operations;
    public ConversationPresentationService(PersonalAnswerContext contexts,ChatToolOperationRepositoryPort operations){this.contexts=contexts;this.operations=operations;}
    public record SourceLink(String alias,String kind,String label) {}
    public record ActionCard(UUID id,String tool,String status,String label,String value,java.time.LocalDate fromDate,
            java.time.LocalDate untilDateExclusive,String timeZone,List<String> details,String errorCode,boolean canUndo,boolean needsClarification,ChatResourceReference resource) {}
    public record TurnView(UUID id,UUID conversationId,long ordinal,UUID clientRequestId,String status,String text,ChatAnswer answer,
            ChatContextScope context,String timeZone,String errorCode,Instant createdAt,Instant finishedAt,String freshness,
            List<SourceLink> sources,boolean contextOmitted,boolean redacted,boolean historyOmitted,int continuationVersion,String pendingPrompt,
            List<ActionCard> actions,List<String> clarifications) {}
    @Transactional(readOnly=true) public List<TurnView> present(Long owner,List<ChatTurn> turns){
        var cache=new HashMap<String,PersonalAnswerManifest>();var failed=new HashSet<String>();
        return turns.stream().map(t->{
            PersonalAnswerManifest manifest=t.manifestJson()==null?null:ChatJson.read(t.manifestJson(),PersonalAnswerManifest.class);
            String freshness=t.redacted()?"REDACTED":"CURRENT";
            if(manifest!=null && t.status().equals("COMPLETED")){
                String key=ChatJson.write(Arrays.asList(manifest.scope(),manifest.fromDate(),manifest.toDate(),manifest.byteBudget()));
                if(!cache.containsKey(key) && !failed.contains(key)){
                    try {cache.put(key,contexts.prepare(new PersonalContextRequest(owner,ContextPurpose.PERSONAL_CHAT,
                            PersonalContextRequest.Scope.valueOf(manifest.scope()),manifest.fromDate(),manifest.toDate(),null,false),manifest.byteBudget()).manifest());}
                    catch(PersonalContextFailure e){failed.add(key);}
                }
                if(failed.contains(key) || !manifest.fingerprint().equals(cache.get(key).fingerprint()))freshness="STALE";
            }
            return new TurnView(t.id(),t.conversationId(),t.ordinal(),t.clientRequestId(),t.status(),t.text(),
                    t.answerJson()==null?null:ChatJson.read(t.answerJson(),ChatAnswer.class),t.context(),t.timeZone(),t.errorCode(),t.createdAt(),t.finishedAt(),
                    freshness,manifest==null || !t.status().equals("COMPLETED")?List.of():manifest.sources().stream()
                    .map(s->new SourceLink(s.alias(),s.kind(),(s.kind().equals("FACT")?"Личные сведения ":s.kind().equals("QUESTION")?"Вопрос ":s.kind().equals("GOAL")?"Цель ":s.kind().equals("FOOD_CATALOG")?"Каталог ":s.kind().equals("JOURNAL_SCOPE")?"Доступные источники ":"Дневник ")+s.alias())).toList(),
                    manifest!=null && manifest.omitted(),t.redacted(),t.historyOmitted(),t.continuationVersion(),t.pendingPrompt(),
                    operations.list(owner,t.id()).stream().map(op->card(t,op)).toList(),operations.clarifications(owner,t.id()));
        }).toList();
    }
    private ActionCard card(ChatTurn turn,ChatToolOperation op){
        var plan=op.plan();var result=op.outcomeJson()==null?null:ChatJson.read(op.outcomeJson(),ChatActionOutcome.class);
        return new ActionCard(op.id(),op.tool(),op.status(),result!=null?result.label():plan==null?"Сведения удалены":plan.label(),
                result!=null?result.value():plan==null?null:plan.value(),result!=null?result.fromDate():plan==null?null:plan.fromDate(),
                result!=null?result.untilDateExclusive():plan==null?null:plan.untilDateExclusive(),result!=null?result.timeZone():plan==null?null:plan.timeZone(),
                plan==null?List.of():plan.details(),op.errorCode(),!turn.active() && op.status().equals("APPLIED") && result!=null && result.undoEligible(),plan!=null && plan.clarification()!=null,
                result!=null?result.resource():plan==null?null:plan.resource());
    }
    public Object source(Long owner,ChatTurn turn,String alias){
        if(turn.manifestJson()==null || turn.redacted() || !turn.status().equals("COMPLETED"))throw new ChatException("NOT_FOUND");
        return contexts.source(owner,ChatJson.read(turn.manifestJson(),PersonalAnswerManifest.class),alias);
    }
}
