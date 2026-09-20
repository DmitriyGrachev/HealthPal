package com.fit.fitnessapp.knowledge.context;
import java.time.*;
import java.time.temporal.ChronoUnit;
public record PersonalContextRequest(Long owner,ContextPurpose purpose,Scope scope,LocalDate fromDate,LocalDate toDate,
        Instant effectiveAt,boolean includeLegacy) {
    public enum Scope { NOW, AT, PERIOD }
    public PersonalContextRequest {
        if(owner==null || owner<1 || (purpose!=ContextPurpose.PERSONAL_OVERVIEW && purpose!=ContextPurpose.PERSONAL_CHAT) || scope==null)
            throw new IllegalArgumentException("Invalid personal context scope");
        if(scope==Scope.PERIOD && (fromDate==null || toDate==null || toDate.isBefore(fromDate) || ChronoUnit.DAYS.between(fromDate,toDate)>365))
            throw new IllegalArgumentException("Period must contain 1 to 366 days");
        if(scope==Scope.AT && effectiveAt==null) throw new IllegalArgumentException("Instant required");
    }
    public static PersonalContextRequest now(Long owner) { return new PersonalContextRequest(owner,ContextPurpose.PERSONAL_OVERVIEW,Scope.NOW,null,null,null,true); }
    public static PersonalContextRequest period(Long owner,LocalDate from,LocalDate to) { return new PersonalContextRequest(owner,ContextPurpose.PERSONAL_OVERVIEW,Scope.PERIOD,from,to,null,true); }
}
