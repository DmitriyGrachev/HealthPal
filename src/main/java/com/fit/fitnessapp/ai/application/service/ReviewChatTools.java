package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.domain.conversation.*;
import com.fit.fitnessapp.experiment.api.PersonalQuestionFailure;
import com.fit.fitnessapp.experiment.application.port.in.QuestionReviewUseCase;
import com.fit.fitnessapp.experiment.application.port.in.QuestionReviewUseCase.*;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;
@Component
public class ReviewChatTools implements ChatDomainTools {
    private final QuestionReviewUseCase commands;private final PersonalQuestionQuery questions;private final Clock clock;private final ChatCommandPolicy policy;
    public ReviewChatTools(QuestionReviewUseCase commands,PersonalQuestionQuery questions,Clock clock,ChatCommandPolicy policy){this.commands=commands;this.questions=questions;this.clock=clock;this.policy=policy;}
    public List<ChatToolDefinition> definitions(){
        var alias=ChatToolSchemas.string("Canonical question Q alias.");
        var time=Map.<String,Object>of("sourceAlias",alias,"localDate",ChatToolSchemas.string("Explicit YYYY-MM-DD; omit if unknown."),
            "localTime",ChatToolSchemas.string("Explicit HH:mm, never invented."),"utcOffset",ChatToolSchemas.string("Only when owner chose a DST offset, e.g. +02:00."));
        return List.of(ChatToolSchemas.definition("review_schedule","Propose a time to revisit a question. Always preview.",time),
            ChatToolSchemas.definition("review_reschedule","Move the active review, retaining its identity. Always preview.",time),
            ChatToolSchemas.definition("review_cancel","Cancel the active review after preview.",Map.of("sourceAlias",alias)),
            ChatToolSchemas.definition("review_complete","Mark review as explicitly completed after preview; does not change the decision.",
                Map.of("sourceAlias",alias,"resultNote",ChatToolSchemas.string("Optional owner's observation, max 2000."))));
    }
    public void captureVersions(Long owner,ChatToolContext context,Map<String,Long> versions){
        for(var source:context.prepared().manifest().sources())if(source.kind().equals("QUESTION")){
            var q=questions.find(owner,source.id()).orElseThrow(()->new ChatException("CONTEXT_CHANGED"));
            if(q.version()!=source.version())throw new ChatException("CONTEXT_CHANGED");
            versions.put("review:"+q.id(),q.activeReview()==null?0:q.activeReview().id());
            versions.put("reviewVersion:"+q.id(),q.activeReview()==null?0:q.activeReview().version());
        }
    }
    public record Saved(UUID epoch,Command command) {}
    public ChatToolPlan normalize(Long owner,UUID operation,ChatToolProposal proposal,ChatToolContext context){
        String tool=proposal.name();Action action=switch(tool){
            case "review_schedule"->Action.SCHEDULE;case "review_reschedule"->Action.RESCHEDULE;case "review_cancel"->Action.CANCEL;case "review_complete"->Action.COMPLETE;default->throw new ChatException("TOOL_NOT_ALLOWED");
        };
        var args=ChatToolSchemas.parse(proposal,action==Action.SCHEDULE || action==Action.RESCHEDULE?Set.of("sourceAlias","localDate","localTime","utcOffset"):
            action==Action.COMPLETE?Set.of("sourceAlias","resultNote"):Set.of("sourceAlias"));
        var manifest=context.prepared().manifest();String alias=ChatToolSchemas.text(args,"sourceAlias");
        if(alias==null || !manifest.scope().equals("NOW"))return missing(tool,"Выбери вопрос из контекста «Сейчас».");
        var source=manifest.sources().stream().filter(s->s.kind().equals("QUESTION") && s.alias().equals(alias)).findFirst().orElseThrow(()->new ChatException("MODEL_TOOL_INVALID"));
        var q=questions.find(owner,source.id()).orElseThrow(()->new ChatException("CONTEXT_CHANGED"));
        if(q.version()!=source.version())throw new ChatException("CONTEXT_CHANGED");
        Long captured=context.versions().get("review:"+q.id()),version=context.versions().get("reviewVersion:"+q.id());
        if(captured==null || version==null || captured!=(q.activeReview()==null?0:q.activeReview().id()) || (q.activeReview()!=null && version!=q.activeReview().version()))throw new ChatException("CONTEXT_CHANGED");
        if(action==Action.SCHEDULE && captured!=0)throw new ChatException("REVIEW_ALREADY_SCHEDULED");
        if(action!=Action.SCHEDULE && captured==0)return missing(tool,"У этого вопроса нет назначенного пересмотра. Сначала выбери дату и время.");
        LocalDate date=null;LocalTime time=null;String zone=null,offset=null;var details=new ArrayList<String>();details.add("Вопрос: "+q.title());
        if(action==Action.SCHEDULE || action==Action.RESCHEDULE){
            zone=action==Action.SCHEDULE?manifest.timeZone():q.activeReview().timeZone();
            date=ChatToolSchemas.date(args,"localDate");if(date==null)date=policy.dateIn(context.commandText(),LocalDate.now(clock.withZone(ZoneId.of(zone))));
            String localTime=ChatToolSchemas.text(args,"localTime");if(date==null || localTime==null)return missing(tool,"Уточни дату и время пересмотра, например завтра в 09:00.");
            try{time=LocalTime.parse(localTime);}catch(DateTimeException invalid){throw new ChatException("INVALID_REVIEW_TIME");}
            TimeSelection selection;
            try{selection=commands.resolveTime(date,time,zone,ChatToolSchemas.text(args,"utcOffset"));}
            catch(PersonalQuestionFailure failure){
                if(failure.code().equals("AMBIGUOUS_REVIEW_TIME"))return missing(tool,"В этот день выбранный час повторяется. Укажи смещение UTC для этого времени.");
                throw failure;
            }
            if(!selection.dueAt().isAfter(clock.instant()))throw new ChatException("REVIEW_TIME_PASSED");
            offset=selection.utcOffset();details.add("Договорённость: "+date+" "+time+" · "+zone+" (UTC"+offset+")");
            if(q.activeReview()!=null)details.add("Было: "+q.activeReview().localDate()+" "+q.activeReview().localTime()+" · "+q.activeReview().timeZone());
        }
        String note=ChatToolSchemas.text(args,"resultNote");if(note!=null)details.add("Моё наблюдение: "+note);
        String label=switch(action){case SCHEDULE->"Назначить пересмотр";case RESCHEDULE->"Перенести пересмотр";case CANCEL->"Отменить пересмотр";case COMPLETE->"Пересмотр состоялся";};
        var command=new Command(operation,action,q.id(),source.version(),action==Action.SCHEDULE?null:captured,action==Action.SCHEDULE?null:version,
            action==Action.SCHEDULE && q.currentDecision()!=null?q.currentDecision().id():null,date,time,zone,offset,note);
        return new ChatToolPlan(tool,ChatJson.write(new Saved(manifest.ownerEpoch(),command)),null,null,null,label,q.title(),date,null,zone,null,true)
            .withDetails(details).withResource(new ChatResourceReference("QUESTION",q.id()));
    }
    private ChatToolPlan missing(String tool,String reason){return new ChatToolPlan(tool,null,null,null,null,"Пересмотр вопроса",null,null,null,null,reason,true);}
    public ChatActionOutcome execute(Long owner,ChatToolPlan plan){
        var saved=ChatJson.read(plan.commandJson(),Saved.class);var receipt=commands.execute(owner,saved.epoch(),saved.command());
        return new ChatActionOutcome(plan.label(),plan.value(),plan.fromDate(),null,plan.timeZone(),null,null,receipt.commandId(),saved.command().expectedQuestionVersion(),receipt.questionVersion(),false,
            new ChatResourceReference("QUESTION",receipt.questionId()));
    }
    public ChatToolPlan undoPlan(Long owner,UUID id,ChatToolOperation original){throw new ChatException("UNDO_CONFLICT");}
}
