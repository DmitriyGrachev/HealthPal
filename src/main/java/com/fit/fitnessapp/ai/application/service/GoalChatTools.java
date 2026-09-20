package com.fit.fitnessapp.ai.application.service;

import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalCommandUseCase.*;
import com.fit.fitnessapp.experiment.query.PersonalGoalQuery;
import org.springframework.stereotype.Component;
import java.util.*;

@Component
public class GoalChatTools implements ChatDomainTools {
    private final PersonalGoalCommandUseCase commands;
    private final PersonalGoalQuery goals;
    public GoalChatTools(PersonalGoalCommandUseCase commands,PersonalGoalQuery goals){this.commands=commands;this.goals=goals;}
    public List<ChatToolDefinition> definitions(){
        var fields=new LinkedHashMap<String,Object>();
        fields.put("sourceAlias",ChatToolSchemas.string("Canonical goal alias G1 for replace/complete."));
        fields.put("name",ChatToolSchemas.string("Goal in the owner's words."));
        fields.put("type",ChatToolSchemas.string("WEIGHT_LOSS, MUSCLE_GAIN, MAINTENANCE, PERFORMANCE, HEALTH, HABIT or CUSTOM."));
        fields.put("metric",ChatToolSchemas.string("WEIGHT, BODY_FAT, STRENGTH, VOLUME, CALORIES, FREQUENCY or CUSTOM."));
        fields.put("minimum",Map.of("type","number"));fields.put("maximum",Map.of("type","number"));
        fields.put("unit",ChatToolSchemas.string("Optional unit supplied by owner."));fields.put("deadline",ChatToolSchemas.string("Optional YYYY-MM-DD supplied by owner."));
        fields.put("outcome",ChatToolSchemas.string("For complete: ACHIEVED or ABANDONED, chosen by owner."));
        return List.of(ChatToolSchemas.definition("goal_choose","Propose a first primary goal; always previewed.",fields),
                ChatToolSchemas.definition("goal_replace","Propose replacing the current primary goal; always previewed.",fields),
                ChatToolSchemas.definition("goal_complete","Propose finishing a current goal; always previewed.",fields),
                ChatToolSchemas.definition("goal_undo","Propose undoing an eligible goal replacement.",Map.of("operationId",ChatToolSchemas.string("App operation UUID."))));
    }
    public void captureVersions(Long owner,ChatToolContext context,Map<String,Long> versions){
        for(var goal:goals.all(owner))versions.put("goal:"+goal.id(),goal.version());
    }
    public ChatToolPlan normalize(Long owner,UUID id,ChatToolProposal proposal,ChatToolContext context){
        var node=ChatToolSchemas.parse(proposal,proposal.name().equals("goal_undo")?Set.of("operationId"):
                Set.of("sourceAlias","name","type","metric","minimum","maximum","unit","deadline","outcome"));
        if(proposal.name().equals("goal_undo")){
            var operation=ChatToolSchemas.uuid(node,"operationId");
            var original=context.undoable().stream().filter(op->op.id().equals(operation) && op.tool().startsWith("goal_")).findFirst();
            if(original.isEmpty())return missing(proposal.name(),"Уточни, какое изменение цели отменить.");
            return undoPlan(owner,id,original.get());
        }
        Action action=switch(proposal.name()){case "goal_choose"->Action.CHOOSE;case "goal_replace"->Action.REPLACE;case "goal_complete"->Action.COMPLETE;default->throw new ChatException("TOOL_NOT_ALLOWED");};
        Long goalId=null;long version=0;
        if(action!=Action.CHOOSE){
            String alias=ChatToolSchemas.text(node,"sourceAlias");
            if(alias==null)return missing(proposal.name(),"Уточни, какую цель изменить.");
            var ref=context.prepared().manifest().sources().stream().filter(s->s.kind().equals("GOAL") && s.alias().equals(alias)).findFirst().orElseThrow(()->new ChatException("MODEL_TOOL_INVALID"));
            goalId=ref.id();Long captured=context.versions().get("goal:"+goalId);
            if(captured==null)throw new ChatException("CONTEXT_CHANGED");version=captured;
        }
        String name=ChatToolSchemas.text(node,"name"),outcome=ChatToolSchemas.text(node,"outcome");
        if(action==Action.COMPLETE && !Set.of("ACHIEVED","ABANDONED").contains(outcome==null?"":outcome))return missing(proposal.name(),"Цель достигнута или ты решил от неё отказаться?");
        if(action!=Action.COMPLETE && (name==null || name.isBlank()))return missing(proposal.name(),"Уточни формулировку новой цели.");
        Parameters parameters=null;
        if(action!=Action.COMPLETE){
            String type=ChatToolSchemas.text(node,"type"),metric=ChatToolSchemas.text(node,"metric");
            parameters=new Parameters(name,type==null?"CUSTOM":type,metric==null?"CUSTOM":metric,number(node,"minimum"),number(node,"maximum"),ChatToolSchemas.text(node,"unit"),ChatToolSchemas.date(node,"deadline"));
        }
        var command=new Command(id,action,goalId,version,null,parameters,outcome);
        var details=new ArrayList<String>();
        if(goalId!=null){Long target=goalId;goals.all(owner).stream().filter(g->g.id().equals(target)).findFirst().ifPresent(g->details.add("Текущая цель: "+g.name()));}
        if(parameters!=null){
            details.add("Новая цель: "+name);
            details.add("Направление: "+label(parameters.type())+"; показатель: "+label(parameters.metric()));
            if(parameters.minimum()!=null || parameters.maximum()!=null)details.add("Диапазон: "+Objects.toString(parameters.minimum(),"—")+" … "+Objects.toString(parameters.maximum(),"—")+" "+Objects.toString(parameters.unit(),""));
            if(parameters.deadline()!=null)details.add("Срок: "+parameters.deadline());
        }else details.add("Завершение: "+(outcome.equals("ACHIEVED")?"цель достигнута":"отказ от цели"));
        return new ChatToolPlan(proposal.name(),ChatJson.write(command),null,goalId,null,"Главная цель",action==Action.COMPLETE?(outcome.equals("ACHIEVED")?"Достигнута":"Отказ от цели"):name,null,null,null,null,true).withDetails(details);
    }
    private String label(String value){return switch(value){case "CUSTOM"->"своё";case "WEIGHT_LOSS"->"снижение веса";case "MUSCLE_GAIN"->"набор мышц";case "MAINTENANCE"->"поддержание";case "PERFORMANCE"->"результат";case "HEALTH"->"самочувствие";case "HABIT"->"привычка";case "WEIGHT"->"вес";case "BODY_FAT"->"доля жира";case "STRENGTH"->"сила";case "VOLUME"->"объём";case "CALORIES"->"калории";case "FREQUENCY"->"частота";default->throw new ChatException("MODEL_TOOL_INVALID");};}
    private Double number(tools.jackson.databind.JsonNode node,String field){var value=node.get(field);if(value==null || value.isNull())return null;if(!value.isNumber())throw new ChatException("MODEL_TOOL_INVALID");return value.asDouble();}
    private ChatToolPlan missing(String tool,String reason){return new ChatToolPlan(tool,null,null,null,null,"Главная цель",null,null,null,null,reason,true);}
    public ChatActionOutcome execute(Long owner,ChatToolPlan plan){
        var receipt=commands.execute(owner,ChatJson.read(plan.commandJson(),Command.class));
        return new ChatActionOutcome(plan.label(),plan.value(),null,null,null,null,receipt.goalId(),receipt.operationId(),receipt.beforeVersion(),receipt.afterVersion(),receipt.undoEligibleAtCommit());
    }
    public ChatToolPlan undoPlan(Long owner,UUID id,ChatToolOperation original){
        var outcome=ChatJson.read(original.outcomeJson(),ChatActionOutcome.class);
        if(!outcome.undoEligible() || outcome.goalId()==null)throw new ChatException("UNDO_CONFLICT");
        var command=new Command(id,Action.UNDO,outcome.goalId(),outcome.afterVersion(),outcome.domainOperationId(),null,null);
        return new ChatToolPlan("goal_undo",ChatJson.write(command),null,outcome.goalId(),original.id(),"Отмена изменения цели",null,null,null,null,null,true);
    }
}
