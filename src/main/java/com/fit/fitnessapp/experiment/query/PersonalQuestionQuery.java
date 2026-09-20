package com.fit.fitnessapp.experiment.query;
import java.time.*;
import java.util.*;
public interface PersonalQuestionQuery {
    List<Summary> list(Long owner,String status,int limit);
    Optional<Summary> find(Long owner,Long id);
    List<Decision> decisions(Long owner,Long id);
    record Summary(Long id,String title,String problemStatement,String status,long version,Instant createdAt,Instant updatedAt,Decision currentDecision,Review activeReview) {}
    record Review(Long id,long version,Instant dueAt,LocalDate localDate,LocalTime localTime,String timeZone,String utcOffset,Long decisionId) {}
    record Decision(Long id,Long questionId,String actionKind,String actionText,String reason,LocalDate decisionDate,String timeZone,
            long version,Long supersedesDecisionId,Instant createdAt) {}
}
