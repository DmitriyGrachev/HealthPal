package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.experiment.application.port.in.PersonalQuestionUseCase.*;
import com.fit.fitnessapp.experiment.api.QuestionContextReference;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;
import tools.jackson.databind.JsonNode;

@Component
public class QuestionChatTools implements ChatDomainTools {
    private final PersonalQuestionUseCase questions;private final QuestionDecisionUseCase decisions;
    private final PersonalQuestionQuery query;private final Clock clock;private final ChatCommandPolicy policy;
    public QuestionChatTools(PersonalQuestionUseCase questions,QuestionDecisionUseCase decisions,PersonalQuestionQuery query,Clock clock,ChatCommandPolicy policy){
        this.questions=questions;this.decisions=decisions;this.query=query;this.clock=clock;this.policy=policy;
    }
    public List<ChatToolDefinition> definitions(){
        var alias=ChatToolSchemas.string("Q alias from canonical context.");
        var refs=Map.<String,Object>of("type","array","items",Map.of("type","string"),"maxItems",10,"description","Optional explicitly selected FACT or JOURNAL_PERIOD aliases from canonical.");
        var create=Map.<String,Object>of("title",ChatToolSchemas.string("Owner's question, max 160."),"problemStatement",ChatToolSchemas.string("What the owner wants to understand, max 4000."),"sourceAliases",refs);
        var edit=new LinkedHashMap<>(create);edit.put("sourceAlias",alias);
        return List.of(ChatToolSchemas.definition("question_create","Save an explicit question after preview.",create),
            ChatToolSchemas.definition("question_edit","Edit the question after preview.",edit),
            ChatToolSchemas.definition("question_resolve","Mark question resolved after preview.",Map.of("sourceAlias",alias)),
            ChatToolSchemas.definition("question_reopen","Reopen a resolved question after preview.",Map.of("sourceAlias",alias)),
            ChatToolSchemas.definition("question_archive","Permanently archive editing of a question after preview.",Map.of("sourceAlias",alias)),
            ChatToolSchemas.definition("question_decide","Record the owner's own choice, not model advice or evidence of efficacy. Always preview.",
                Map.of("sourceAlias",alias,"actionKind",ChatToolSchemas.string("ACTION or NO_CHANGE"),"actionText",ChatToolSchemas.string("Owner's action, max 2000."),
                    "reason",ChatToolSchemas.string("Optional owner's reason, max 2000."),"decisionDate",ChatToolSchemas.string("Owner-selected YYYY-MM-DD, not future."),"sourceAliases",refs)));
    }
    public void captureVersions(Long owner,ChatToolContext context,Map<String,Long> versions){
        for(var ref:context.prepared().manifest().sources())if(ref.kind().equals("QUESTION")){
            var q=query.find(owner,ref.id()).orElseThrow(()->new ChatException("CONTEXT_CHANGED"));
            if(q.version()!=ref.version())throw new ChatException("CONTEXT_CHANGED");
            versions.put("question:"+q.id(),q.version());
            versions.put("decision:"+q.id(),q.currentDecision()==null?0L:q.currentDecision().id());
        }
    }
    public record Saved(UUID epoch,PersonalQuestionUseCase.Command question,QuestionDecisionUseCase.Command decision) {}
    public ChatToolPlan normalize(Long owner,UUID operation,ChatToolProposal proposal,ChatToolContext context){
        String tool=proposal.name();
        Set<String> allowed=switch(tool){
            case "question_create"->Set.of("title","problemStatement","sourceAliases");
            case "question_edit"->Set.of("sourceAlias","title","problemStatement","sourceAliases");
            case "question_decide"->Set.of("sourceAlias","actionKind","actionText","reason","decisionDate","sourceAliases");
            case "question_resolve","question_reopen","question_archive"->Set.of("sourceAlias");
            default->throw new ChatException("TOOL_NOT_ALLOWED");
        };
        var args=ChatToolSchemas.parse(proposal,allowed);var manifest=context.prepared().manifest();
        Long questionId=null;long version=0;Details existing=null;
        if(!tool.equals("question_create")){
            String alias=ChatToolSchemas.text(args,"sourceAlias");
            if(alias==null || !manifest.scope().equals("NOW"))return missing(tool,"Выбери вопрос из контекста «Сейчас».");
            var ref=manifest.sources().stream().filter(s->s.kind().equals("QUESTION") && s.alias().equals(alias)).findFirst().orElseThrow(()->new ChatException("MODEL_TOOL_INVALID"));
            questionId=ref.id();Long captured=context.versions().get("question:"+questionId);
            if(captured==null)throw new ChatException("CONTEXT_CHANGED");version=captured;
            existing=questions.details(owner,questionId);
            if(existing.question().version()!=version)throw new ChatException("CONTEXT_CHANGED");
        }
        List<QuestionContextReference> references=references(args,context);
        var details=new ArrayList<String>();Saved saved;String value;LocalDate date=null;
        if(existing!=null)details.add("Вопрос: "+existing.question().title());
        if(tool.equals("question_decide")){
            String kind=ChatToolSchemas.text(args,"actionKind"),action=ChatToolSchemas.text(args,"actionText"),reason=ChatToolSchemas.text(args,"reason");
            if(!Set.of("ACTION","NO_CHANGE").contains(kind==null?"":kind))return missing(tool,"Что выбираешь: попробовать изменение или пока ничего не менять?");
            if(kind.equals("ACTION") && (action==null || action.isBlank()))return missing(tool,"Уточни своё решение.");
            date=ChatToolSchemas.date(args,"decisionDate");
            if(date==null)date=policy.dateIn(context.commandText(),LocalDate.now(clock.withZone(ZoneId.of(manifest.timeZone()))));
            if(date==null)return missing(tool,"За какую дату сохранить решение? Например, сегодня.");
            if(date.isAfter(LocalDate.now(clock.withZone(ZoneId.of(manifest.timeZone())))))throw new ChatException("INVALID_REQUEST");
            Long current=context.versions().get("decision:"+questionId);
            if(current==null)throw new ChatException("CONTEXT_CHANGED");
            value=kind.equals("NO_CHANGE")?"Пока ничего не менять":action;
            details.add("Мой выбор: "+value);if(reason!=null)details.add("Причина: "+reason);details.add("Дата решения: "+date+" · "+manifest.timeZone());
            saved=new Saved(manifest.ownerEpoch(),null,new QuestionDecisionUseCase.Command(operation,questionId,version,current==0?null:current,kind,action,reason,date,references));
        }else{
            Action action=switch(tool){case "question_create"->Action.CREATE;case "question_edit"->Action.EDIT;case "question_resolve"->Action.RESOLVE;case "question_reopen"->Action.REOPEN;default->Action.ARCHIVE;};
            String title=null,problem=null;
            if(action==Action.CREATE || action==Action.EDIT){
                title=text(args,"title",160);problem=text(args,"problemStatement",4000);
                if(title==null || title.isBlank() || problem==null || problem.isBlank())return missing(tool,"Уточни название вопроса и что хочешь понять.");
                details.add("Формулировка: "+problem);
                if(action==Action.EDIT && !args.has("sourceAliases"))references=existing.references().stream().map(v->v.reference()).toList();
                value=title;
            }else value=switch(action){case RESOLVE->"Завершить вопрос";case REOPEN->"Открыть вопрос снова";default->"Архивировать вопрос. Редактирование и новые решения будут закрыты.";};
            saved=new Saved(manifest.ownerEpoch(),new Command(operation,action,questionId,version,title,problem,references,action==Action.CREATE?context.conversationId():null),null);
        }
        if(!references.isEmpty())details.add("Выбрано оснований: "+references.size());
        return new ChatToolPlan(tool,ChatJson.write(saved),null,null,null,tool.equals("question_decide")?"Моё решение":"Мой вопрос",value,date,null,
                date==null?null:manifest.timeZone(),null,true).withDetails(details).withResource(questionId==null?null:new ChatResourceReference("QUESTION",questionId));
    }
    private List<QuestionContextReference> references(JsonNode args,ChatToolContext context){
        var aliases=args.get("sourceAliases");if(aliases==null || aliases.isNull())return List.of();
        if(!aliases.isArray() || aliases.size()>10)throw new ChatException("MODEL_TOOL_INVALID");
        var manifest=context.prepared().manifest();var result=new ArrayList<QuestionContextReference>();
        for(var alias:aliases){
            if(!alias.isString())throw new ChatException("MODEL_TOOL_INVALID");
            var ref=manifest.sources().stream().filter(s->Set.of("FACT","JOURNAL_PERIOD").contains(s.kind()) && s.alias().equals(alias.asString())).findFirst().orElseThrow(()->new ChatException("MODEL_TOOL_INVALID"));
            if(ref.kind().equals("JOURNAL_PERIOD")){
                var item=JournalChatTools.canonical(context).stream().filter(i->i.path("alias").asString().equals(ref.alias())).findFirst().orElseThrow(()->new ChatException("CONTEXT_CHANGED"));
                result.add(QuestionContextReference.journal(LocalDate.parse(item.path("fromDate").asString()),LocalDate.parse(item.path("toDate").asString()),item.path("timeZone").asString(),item.path("fingerprint").asString()));continue;
            }
            Long version=context.versions().get("fact:"+ref.entryId());if(version==null)throw new ChatException("CONTEXT_CHANGED");
            result.add(new QuestionContextReference(ref.entryId(),ref.segmentId(),ref.id(),version,ref.sourceVersion(),manifest.scope(),manifest.fromDate(),manifest.toDate()));
        }
        try{return QuestionContextReference.canonical(result);}catch(IllegalArgumentException e){throw new ChatException("MODEL_TOOL_INVALID");}
    }
    private String text(JsonNode args,String name,int max){var value=args.get(name);if(value==null || value.isNull())return null;if(!value.isString() || value.asString().length()>max)throw new ChatException("MODEL_TOOL_INVALID");return value.asString().strip();}
    private ChatToolPlan missing(String tool,String reason){return new ChatToolPlan(tool,null,null,null,null,"Мой вопрос",null,null,null,null,reason,true);}
    public ChatActionOutcome execute(Long owner,ChatToolPlan plan){
        var saved=ChatJson.read(plan.commandJson(),Saved.class);
        var result=saved.question()!=null?questions.execute(owner,saved.epoch(),saved.question()):decisions.execute(owner,saved.epoch(),saved.decision());
        return new ChatActionOutcome(plan.label(),plan.value(),plan.fromDate(),null,plan.timeZone(),null,null,result.commandId(),result.beforeVersion(),result.afterVersion(),false,new ChatResourceReference("QUESTION",result.questionId()));
    }
    public ChatToolPlan undoPlan(Long owner,UUID id,ChatToolOperation original){throw new ChatException("UNDO_CONFLICT");}
}
