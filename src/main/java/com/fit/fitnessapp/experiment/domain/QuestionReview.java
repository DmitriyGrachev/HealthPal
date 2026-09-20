package com.fit.fitnessapp.experiment.domain;
import com.fit.fitnessapp.experiment.api.PersonalQuestionFailure;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

public record QuestionReview(Long id,Long owner,Long questionId,Long decisionId,Schedule schedule,String status,long version,
        String resultNote,Instant createdAt,Instant updatedAt,Instant completedAt) {
    public record Schedule(LocalDate localDate,LocalTime localTime,String timeZone,String utcOffset,Instant dueAt) {}
    public QuestionReview {
        if(owner==null || owner<1 || questionId==null || questionId<1 || schedule==null || version<0
                || !Set.of("SCHEDULED","COMPLETED","CANCELLED").contains(status) || createdAt==null || updatedAt==null)
            throw new PersonalQuestionFailure("INVALID_REQUEST");
        if(resultNote!=null && resultNote.length()>2000)throw new PersonalQuestionFailure("INVALID_REQUEST");
    }
    public static Schedule resolve(LocalDate date,LocalTime time,String zone,String offset){
        if(date==null || time==null || time.getSecond()!=0 || time.getNano()!=0 || zone==null)throw new PersonalQuestionFailure("INVALID_REVIEW_TIME");
        try{
            var local=LocalDateTime.of(date,time);var offsets=ZoneId.of(zone).getRules().getValidOffsets(local);
            if(offsets.isEmpty())throw new PersonalQuestionFailure("INVALID_REVIEW_TIME");
            if(offsets.size()>1 && (offset==null || offset.isBlank()))throw new PersonalQuestionFailure("AMBIGUOUS_REVIEW_TIME");
            var selected=offset==null || offset.isBlank()?offsets.getFirst():ZoneOffset.of(offset);
            if(!offsets.contains(selected))throw new PersonalQuestionFailure("INVALID_REVIEW_TIME");
            return new Schedule(date,time,zone,selected.getId(),local.toInstant(selected));
        }catch(DateTimeException e){throw new PersonalQuestionFailure("INVALID_REVIEW_TIME");}
    }
    public static QuestionReview schedule(Long owner,Long question,Long decision,Schedule schedule,Clock clock){
        future(schedule,clock);var now=clock.instant().truncatedTo(ChronoUnit.MICROS);
        return new QuestionReview(null,owner,question,decision,schedule,"SCHEDULED",0,null,now,now,null);
    }
    public QuestionReview reschedule(long expected,Schedule next,Clock clock){
        check(expected);future(next,clock);
        return new QuestionReview(id,owner,questionId,decisionId,next,status,version+1,null,createdAt,clock.instant().truncatedTo(ChronoUnit.MICROS),null);
    }
    public QuestionReview finish(long expected,String target,String note,Clock clock){
        check(expected);if(!Set.of("COMPLETED","CANCELLED").contains(target))throw new PersonalQuestionFailure("INVALID_REQUEST");
        var now=clock.instant().truncatedTo(ChronoUnit.MICROS);
        String result=target.equals("COMPLETED") && note!=null && !note.isBlank()?note.strip():null;
        return new QuestionReview(id,owner,questionId,decisionId,schedule,target,version+1,result,createdAt,now,target.equals("COMPLETED")?now:null);
    }
    private void check(long expected){if(version!=expected)throw new PersonalQuestionFailure("VERSION_CONFLICT");if(!status.equals("SCHEDULED"))throw new PersonalQuestionFailure("REVIEW_STATE_CONFLICT");}
    private static void future(Schedule schedule,Clock clock){if(!schedule.dueAt().isAfter(clock.instant()))throw new PersonalQuestionFailure("REVIEW_TIME_PASSED");}
    public String dueState(Instant now){
        if(!status.equals("SCHEDULED"))return status;
        if(now.isBefore(schedule.dueAt()))return "UPCOMING";
        return now.atZone(ZoneId.of(schedule.timeZone())).toLocalDate().isAfter(schedule.localDate())?"OVERDUE":"DUE";
    }
}
