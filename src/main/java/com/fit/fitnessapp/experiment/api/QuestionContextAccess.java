package com.fit.fitnessapp.experiment.api;
import java.util.List;
public interface QuestionContextAccess {
    void validate(Long owner,List<QuestionContextReference> references);
    void record(Long owner,Long decision,List<QuestionContextReference> references);
    List<View> read(Long owner,List<QuestionContextReference> references);
    record View(QuestionContextReference reference,String label,String value,String state) {}
}
