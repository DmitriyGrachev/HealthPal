package com.fit.fitnessapp.ai.domain.conversation;
import java.time.LocalDate;
import java.util.UUID;
public record ChatActionOutcome(String label,String value,LocalDate fromDate,LocalDate untilDateExclusive,String timeZone,
        UUID entryId,Long goalId,UUID domainOperationId,long beforeVersion,long afterVersion,boolean undoEligible,ChatResourceReference resource) {
    public ChatActionOutcome(String label,String value,LocalDate fromDate,LocalDate untilDateExclusive,String timeZone,
            UUID entryId,Long goalId,UUID domainOperationId,long beforeVersion,long afterVersion,boolean undoEligible){
        this(label,value,fromDate,untilDateExclusive,timeZone,entryId,goalId,domainOperationId,beforeVersion,afterVersion,undoEligible,null);
    }
}
