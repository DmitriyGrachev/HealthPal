package com.fit.fitnessapp.experiment.application.port.in;
import com.fit.fitnessapp.experiment.api.QuestionContextReference;
import java.time.LocalDate;
import java.util.*;
public interface QuestionDecisionUseCase {
    PersonalQuestionUseCase.Receipt execute(Long owner,UUID epoch,Command command);
    Optional<PersonalQuestionUseCase.Receipt> receipt(Long owner,UUID commandId);
    record Command(UUID commandId,Long questionId,long expectedQuestionVersion,Long expectedCurrentDecisionId,String actionKind,
            String actionText,String reason,LocalDate decisionDate,List<QuestionContextReference> references) {
        public Command { references=QuestionContextReference.canonical(references); }
    }
}
