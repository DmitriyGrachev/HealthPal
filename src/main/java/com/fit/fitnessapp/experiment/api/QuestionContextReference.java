package com.fit.fitnessapp.experiment.api;
import java.time.LocalDate;
import java.util.*;
/** Explicit versioned selection. No source text is stored in a question link. */
public record QuestionContextReference(UUID entryId,UUID segmentId,Long claimId,long entryVersion,long sourceVersion,
        String scope,LocalDate fromDate,LocalDate toDate,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String kind,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String fingerprint,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String timeZone) {
    public QuestionContextReference(UUID entryId,UUID segmentId,Long claimId,long entryVersion,long sourceVersion,String scope,LocalDate fromDate,LocalDate toDate){this(entryId,segmentId,claimId,entryVersion,sourceVersion,scope,fromDate,toDate,null,null,null);}
    @com.fasterxml.jackson.annotation.JsonAnySetter public void unknown(String name,Object value){throw new IllegalArgumentException("Unknown field");}
    public QuestionContextReference {
        if("FACT".equals(kind))kind=null;
        if(scope==null || !Set.of("NOW","PERIOD").contains(scope))throw new IllegalArgumentException("Invalid reference scope");
        if(kind==null){
            if(entryId==null || segmentId==null || claimId==null || claimId<1 || entryVersion<1 || sourceVersion<1 || fingerprint!=null || timeZone!=null)throw new IllegalArgumentException("Invalid question context reference");
        }else{
            if(!kind.equals("JOURNAL_PERIOD") || entryId!=null || segmentId!=null || claimId!=null || entryVersion!=0 || sourceVersion!=0 || !scope.equals("PERIOD") || fingerprint==null || !fingerprint.matches("[0-9a-f]{64}") || timeZone==null)throw new IllegalArgumentException("Invalid journal reference");
            java.time.ZoneId.of(timeZone);
        }
        if(scope.equals("NOW") && (fromDate!=null || toDate!=null))throw new IllegalArgumentException("NOW has no dates");
        if(scope.equals("PERIOD") && (fromDate==null || toDate==null || toDate.isBefore(fromDate)
                || java.time.temporal.ChronoUnit.DAYS.between(fromDate,toDate)>365))throw new IllegalArgumentException("Invalid reference period");
        if(kind!=null && java.time.temporal.ChronoUnit.DAYS.between(fromDate,toDate)>30)throw new IllegalArgumentException("Invalid journal period");
    }
    public String type(){return kind==null?"FACT":kind;}
    public static QuestionContextReference journal(LocalDate from,LocalDate to,String zone,String fingerprint){return new QuestionContextReference(null,null,null,0,0,"PERIOD",from,to,"JOURNAL_PERIOD",fingerprint,zone);}
    public static List<QuestionContextReference> canonical(List<QuestionContextReference> refs){
        if(refs==null)return List.of();if(refs.size()>10)throw new IllegalArgumentException("At most ten references");
        var ids=new HashSet<String>();for(var ref:refs)if(ref==null || !ids.add(ref.kind==null?"FACT:"+ref.segmentId():"JOURNAL:"+ref.fromDate()+":"+ref.toDate()))throw new IllegalArgumentException("Duplicate reference");
        return refs.stream().sorted(Comparator.comparing(QuestionContextReference::type).thenComparing(QuestionContextReference::entryId,Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(QuestionContextReference::segmentId,Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(QuestionContextReference::fromDate,Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(QuestionContextReference::toDate,Comparator.nullsFirst(Comparator.naturalOrder()))).toList();
    }
}
