package com.fit.fitnessapp.experiment.application.port.in;
import com.fit.fitnessapp.experiment.api.*;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import java.time.Instant;
import java.util.*;
public interface PersonalQuestionUseCase {
    Receipt execute(Long owner,UUID epoch,Command command);
    Optional<Receipt> receipt(Long owner,UUID commandId);
    Details details(Long owner,Long questionId);
    enum Action { CREATE, EDIT, RESOLVE, REOPEN, ARCHIVE, LINK_CONVERSATION }
    record Command(UUID commandId,Action action,Long questionId,long expectedVersion,String title,String problemStatement,
            List<QuestionContextReference> references,UUID conversationId) {
        public Command { references=QuestionContextReference.canonical(references); }
    }
    record Receipt(UUID commandId,String action,Long questionId,long beforeVersion,long afterVersion,Long decisionId,Instant committedAt) {}
    record DecisionDetails(PersonalQuestionQuery.Decision decision,List<QuestionContextAccess.View> references) {}
    record Details(PersonalQuestionQuery.Summary question,List<DecisionDetails> decisions,List<QuestionContextAccess.View> references,List<UUID> conversations) {}
}
