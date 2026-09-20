package com.fit.fitnessapp.experiment.domain;
import java.time.*;
public record QuestionDecision(Long id,Long owner,Long questionId,String actionKind,String actionText,String reason,
        LocalDate decisionDate,String timeZone,long version,Long supersedesDecisionId,Instant createdAt) {
    public QuestionDecision {
        if(owner==null || owner<1 || questionId==null || questionId<1 || version<1 || decisionDate==null || createdAt==null)
            throw new IllegalArgumentException("Invalid decision identity");
        ZoneId.of(timeZone);
        if(!"ACTION".equals(actionKind) && !"NO_CHANGE".equals(actionKind))throw new IllegalArgumentException("Invalid decision kind");
        if("NO_CHANGE".equals(actionKind))actionText="Пока ничего не менять";
        if(actionText==null || actionText.isBlank() || actionText.strip().length()>2000)throw new IllegalArgumentException("Decision action required");
        actionText=actionText.strip();reason=reason==null || reason.isBlank()?null:reason.strip();
        if(reason!=null && reason.length()>2000)throw new IllegalArgumentException("Decision reason too long");
    }
}
