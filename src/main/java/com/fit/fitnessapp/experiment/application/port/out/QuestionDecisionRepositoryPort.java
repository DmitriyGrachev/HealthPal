package com.fit.fitnessapp.experiment.application.port.out;
import com.fit.fitnessapp.experiment.domain.QuestionDecision;
import java.util.Optional;
public interface QuestionDecisionRepositoryPort {
    Optional<QuestionDecision> latest(Long owner,Long question);
    QuestionDecision insert(QuestionDecision decision);
}
