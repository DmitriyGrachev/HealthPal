package com.fit.fitnessapp.experiment.application.port.in;
import java.time.*;
import java.util.*;
public interface QuestionReviewUseCase {
    enum Action { SCHEDULE, RESCHEDULE, CANCEL, COMPLETE }
    record Command(UUID commandId,Action action,Long questionId,long expectedQuestionVersion,Long reviewId,Long expectedReviewVersion,
        Long decisionId,LocalDate localDate,LocalTime localTime,String timeZone,String utcOffset,String resultNote) {}
    record Receipt(UUID commandId,String action,Long questionId,Long reviewId,long beforeVersion,long afterVersion,long questionVersion,Instant committedAt) {}
    record TimeSelection(LocalDate localDate,LocalTime localTime,String timeZone,String utcOffset,Instant dueAt) {}
    Receipt execute(Long owner,UUID epoch,Command command);
    Optional<Receipt> receipt(Long owner,UUID commandId);
    TimeSelection resolveTime(LocalDate date,LocalTime time,String zone,String offset);
}
