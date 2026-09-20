package com.fit.fitnessapp.knowledge.context;
import java.util.*;
public interface PersonalAnswerUsage {
    void validateAndRecord(Long owner,PersonalAnswerManifest manifest,Set<String> citedAliases,UUID turn);
}
