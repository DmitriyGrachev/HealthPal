package com.fit.fitnessapp.ai.application.service;

import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase;
import com.fit.fitnessapp.knowledge.application.port.in.PersonalContextCommandUseCase.*;
import com.fit.fitnessapp.knowledge.context.*;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;

@Component
public class PersonalChatTools implements ChatDomainTools {
    private final PersonalContextCommandUseCase commands;
    private final PersonalFactQuery facts;
    private final ChatCommandPolicy policy;
    private final Clock clock;
    public PersonalChatTools(PersonalContextCommandUseCase commands,PersonalFactQuery facts,ChatCommandPolicy policy,Clock clock) {
        this.commands=commands;this.facts=facts;this.policy=policy;this.clock=clock;
    }
    public List<ChatToolDefinition> definitions() {
        var fields=new LinkedHashMap<String,Object>();
        fields.put("sourceAlias",ChatToolSchemas.string("Alias F1 etc. from canonical context. Required for an existing fact."));
        fields.put("key",ChatToolSchemas.string("For create: schedule.work, schedule.training, preference.food, constraint.activity, state.routine, context.other, event.personal."));
        fields.put("value",ChatToolSchemas.string("The owner's exact value, never a model inference."));
        fields.put("fromDate",ChatToolSchemas.string("YYYY-MM-DD, only if the owner specified it. Omit unknown dates."));
        fields.put("untilDateExclusive",ChatToolSchemas.string("Optional exclusive end YYYY-MM-DD. Do not invent."));
        return List.of(ChatToolSchemas.definition("personal_create","Propose saving a new personal fact.",fields),
                ChatToolSchemas.definition("personal_change","Propose a life change from a date; preserve earlier history.",fields),
                ChatToolSchemas.definition("personal_correct","Propose correcting a mistaken fact or period. Always previewed.",fields),
                ChatToolSchemas.definition("personal_retire","Propose ending a fact's validity; keep history.",fields),
                ChatToolSchemas.definition("personal_undo","Propose undoing an eligible saved personal operation.",Map.of("operationId",ChatToolSchemas.string("App operation UUID from available operations."))));
    }
    public void captureVersions(Long owner,ChatToolContext context,Map<String,Long> versions) {
        for(var source:context.prepared().manifest().sources())if(source.kind().equals("FACT"))
            versions.computeIfAbsent("fact:"+source.entryId(),ignored->facts.target(owner,source.entryId()).version());
    }
    public ChatToolPlan normalize(Long owner,UUID id,ChatToolProposal proposal,ChatToolContext context) {
        var args=ChatToolSchemas.parse(proposal,proposal.name().equals("personal_undo")?Set.of("operationId"):
                Set.of("sourceAlias","key","value","fromDate","untilDateExclusive"));
        if(proposal.name().equals("personal_undo")) {
            var target=ChatToolSchemas.uuid(args,"operationId");
            var previous=context.undoable().stream().filter(op->op.id().equals(target) && op.tool().startsWith("personal_")).findFirst();
            if(previous.isEmpty())return missing(proposal.name(),"Уточни, какое сохранённое изменение отменить.");
            return undoPlan(owner,id,previous.get());
        }
        Action action=switch(proposal.name()){case "personal_create"->Action.CREATE;case "personal_change"->Action.CHANGE;case "personal_correct"->Action.CORRECT;case "personal_retire"->Action.RETIRE;default->throw new ChatException("TOOL_NOT_ALLOWED");};
        String key=ChatToolSchemas.text(args,"key"),value=ChatToolSchemas.text(args,"value");
        UUID entry=null,segment=null;long version=0;PersonalFactView old=null;
        if(action!=Action.CREATE) {
            String alias=ChatToolSchemas.text(args,"sourceAlias");
            if(alias==null)return missing(proposal.name(),"Уточни, какое из личных сведений изменить.");
            var ref=context.prepared().manifest().sources().stream().filter(s->s.kind().equals("FACT") && s.alias().equals(alias)).findFirst()
                    .orElseThrow(()->new ChatException("MODEL_TOOL_INVALID"));
            var target=facts.target(owner,ref.entryId());
            Long captured=context.versions().get("fact:"+ref.entryId());
            if(captured==null || captured!=target.version())throw new ChatException("CONTEXT_CHANGED");
            entry=target.id();version=captured;segment=ref.segmentId();key=target.key();
            old=target.segments().stream().filter(s->s.segmentId().equals(ref.segmentId())).findFirst().orElseThrow(()->new ChatException("CONTEXT_CHANGED"));
        }
        if(key==null || (action!=Action.RETIRE && (value==null || value.isBlank())))return missing(proposal.name(),"Уточни, что именно сохранить.");
        String zone=context.prepared().manifest().timeZone();
        LocalDate explicit=policy.dateIn(context.commandText(),LocalDate.now(clock.withZone(ZoneId.of(zone))));
        LocalDate suggested=ChatToolSchemas.date(args,"fromDate");
        LocalDate from=explicit;
        boolean preview=false;
        if(action==Action.CORRECT) {from=suggested==null?(explicit==null?old.fromDate():explicit):suggested;preview=true;}
        else if(explicit==null || (suggested!=null && !suggested.equals(explicit)))return missing(proposal.name(),"Уточни дату начала в формате ГГГГ-ММ-ДД или напиши «сегодня», «завтра».");
        LocalDate until=ChatToolSchemas.date(args,"untilDateExclusive");
        if(until!=null)preview=true;
        if(action==Action.CORRECT && !args.has("untilDateExclusive"))until=old.untilDateExclusive();
        if(key.equals("event.personal"))until=from.plusDays(1);
        var command=new Command(id,action,entry,version,segment,null,key,value,from,until,zone,null,false);
        var plan=new ChatToolPlan(proposal.name(),ChatJson.write(command),entry,null,null,label(key),value,from,until,zone,null,preview);
        var previewData=commands.preview(owner,command);
        var details=new ArrayList<String>();
        previewData.before().forEach(p->details.add("Было: "+period(p)));
        previewData.after().forEach(p->details.add("Будет: "+period(p)));
        if(previewData.after().isEmpty())details.add("После изменения действующих периодов нет.");
        return plan.withDetails(details);
    }
    private String period(PersonalContextCommandUseCase.Period period){return period.value()+" · с "+period.fromDate()+
            (period.untilDateExclusive()==null?" без даты окончания":" до "+period.untilDateExclusive()+" (не включая)")+" · "+period.timeZone();}
    private ChatToolPlan missing(String tool,String reason) { return new ChatToolPlan(tool,null,null,null,null,"Личные сведения",null,null,null,null,reason,true); }
    private String label(String key) {
        return switch(key){case "schedule.work"->"Рабочий график";case "schedule.training"->"Время тренировок";case "preference.food"->"Предпочтения в питании";
            case "constraint.activity"->"Что учитывать при активности";case "state.routine"->"Временные обстоятельства";case "event.personal"->"Событие";case "context.other"->"Другое обо мне";default->throw new ChatException("MODEL_TOOL_INVALID");};
    }
    public ChatActionOutcome execute(Long owner,ChatToolPlan plan) {
        var receipt=commands.execute(owner,ChatJson.read(plan.commandJson(),Command.class));
        if(!receipt.outcome().equals("APPLIED"))throw new ChatException("SOURCE_FORGOTTEN");
        return new ChatActionOutcome(plan.label(),plan.value(),plan.fromDate(),plan.untilDateExclusive(),plan.timeZone(),receipt.entryId(),null,
                receipt.operationId(),receipt.beforeVersion(),receipt.afterVersion(),receipt.undoEligibleAtCommit());
    }
    public ChatToolPlan undoPlan(Long owner,UUID id,ChatToolOperation original) {
        var outcome=ChatJson.read(original.outcomeJson(),ChatActionOutcome.class);
        if(!outcome.undoEligible() || outcome.entryId()==null)throw new ChatException("UNDO_CONFLICT");
        var command=new Command(id,Action.UNDO,outcome.entryId(),outcome.afterVersion(),null,outcome.domainOperationId(),null,null,null,null,null,null,false);
        return new ChatToolPlan("personal_undo",ChatJson.write(command),outcome.entryId(),null,original.id(),"Отмена: "+outcome.label(),null,null,null,null,null,true);
    }
}
