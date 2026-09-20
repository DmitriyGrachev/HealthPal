package com.fit.fitnessapp.experiment.api;
import java.time.LocalDate;
import java.util.*;
/** Explicit versioned selection. No source text is stored in a question link. */
public record QuestionContextReference(UUID entryId,UUID segmentId,Long claimId,long entryVersion,long sourceVersion,
        String scope,LocalDate fromDate,LocalDate toDate) {
    @com.fasterxml.jackson.annotation.JsonAnySetter public void unknown(String name,Object value){throw new IllegalArgumentException("Unknown field");}
    public QuestionContextReference {
        if(entryId==null || segmentId==null || claimId==null || claimId<1 || entryVersion<1 || sourceVersion<1
                || scope==null || !Set.of("NOW","PERIOD").contains(scope))throw new IllegalArgumentException("Invalid question context reference");
        if(scope.equals("NOW") && (fromDate!=null || toDate!=null))throw new IllegalArgumentException("NOW has no dates");
        if(scope.equals("PERIOD") && (fromDate==null || toDate==null || toDate.isBefore(fromDate)
                || java.time.temporal.ChronoUnit.DAYS.between(fromDate,toDate)>365))throw new IllegalArgumentException("Invalid reference period");
    }
    public static List<QuestionContextReference> canonical(List<QuestionContextReference> refs){
        if(refs==null)return List.of();if(refs.size()>10)throw new IllegalArgumentException("At most ten references");
        var ids=new HashSet<UUID>();for(var ref:refs)if(ref==null || !ids.add(ref.segmentId()))throw new IllegalArgumentException("Duplicate reference");
        return refs.stream().sorted(Comparator.comparing(QuestionContextReference::entryId).thenComparing(QuestionContextReference::segmentId)).toList();
    }
}
