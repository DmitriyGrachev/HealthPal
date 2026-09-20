package com.fit.fitnessapp.experiment.application.port.out;
import com.fit.fitnessapp.experiment.domain.QuestionReview;
import com.fit.fitnessapp.experiment.application.port.in.QuestionReviewUseCase.Receipt;
import java.time.Instant;
import java.util.*;
public interface QuestionReviewRepositoryPort {
    record StoredReceipt(String fingerprint,Receipt receipt) {}
    Optional<QuestionReview> load(Long owner,Long id);
    Optional<QuestionReview> findActive(Long owner,Long question);
    QuestionReview insert(QuestionReview review);
    boolean update(QuestionReview review,long expected);
    void cancelForQuestion(Long owner,Long question,Instant now);
    Optional<StoredReceipt> receipt(Long owner,UUID command);
    void record(Long owner,String fingerprint,Receipt receipt);
}
