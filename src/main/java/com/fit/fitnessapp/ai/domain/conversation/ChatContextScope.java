package com.fit.fitnessapp.ai.domain.conversation;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
public record ChatContextScope(String scope, LocalDate fromDate, LocalDate toDate) {
    public ChatContextScope {
        if (!"NOW".equals(scope) && !"PERIOD".equals(scope)) throw new ChatException("INVALID_CONTEXT");
        if ("NOW".equals(scope) && (fromDate!=null || toDate!=null)) throw new ChatException("INVALID_CONTEXT");
        if ("PERIOD".equals(scope) && (fromDate==null || toDate==null || toDate.isBefore(fromDate)
                || ChronoUnit.DAYS.between(fromDate,toDate)>365)) throw new ChatException("INVALID_CONTEXT");
    }
    public static ChatContextScope now() { return new ChatContextScope("NOW",null,null); }
}
