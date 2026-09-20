package com.fit.fitnessapp.experiment.application.port.out;
import com.fit.fitnessapp.experiment.api.QuestionContextReference;
import com.fit.fitnessapp.experiment.application.port.in.PersonalQuestionUseCase.Receipt;
import java.time.Instant;
import java.util.*;
public interface PersonalQuestionRepositoryPort {
    boolean lockOwner(Long owner,UUID epoch);
    Optional<StoredReceipt> receipt(Long owner,String kind,UUID id);
    void record(Long owner,String kind,String fingerprint,Receipt receipt);
    void replaceReferences(Long owner,Long question,Long decision,List<QuestionContextReference> refs,Instant now);
    List<QuestionContextReference> references(Long owner,Long question,Long decision);
    void linkConversation(Long owner,Long question,UUID conversation,Instant now);
    List<UUID> conversations(Long owner,Long question);
    record StoredReceipt(String fingerprint,Receipt receipt) {}
}
