package com.fit.fitnessapp.experiment.query;
import java.time.*;
import java.util.*;
public interface QuestionReviewQuery {
    record View(Long id,Long questionId,String questionTitle,String questionStatus,long questionVersion,Long decisionId,
        Instant dueAt,LocalDate localDate,LocalTime localTime,String timeZone,String utcOffset,String status,String dueState,long version,
        String resultNote,Instant createdAt,Instant updatedAt,Instant completedAt) {}
    Optional<View> active(Long owner,Long question);
    Optional<View> find(Long owner,Long id);
    List<View> history(Long owner,Long question);
    List<View> scheduled(Long owner,int limit);
    Optional<View> next(Long owner,Instant now,boolean due);
    long scheduledCount(Long owner);
}
