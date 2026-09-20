package com.fit.fitnessapp.knowledge.context;
import java.util.*;
public interface PersonalAnswerContext {
    record Prepared(PersonalAnswerManifest manifest,List<Map<String,Object>> data) {}
    Prepared prepare(PersonalContextRequest request,int byteBudget);
    boolean fresh(Long owner,PersonalAnswerManifest manifest);
    Object source(Long owner,PersonalAnswerManifest manifest,String alias);
}
