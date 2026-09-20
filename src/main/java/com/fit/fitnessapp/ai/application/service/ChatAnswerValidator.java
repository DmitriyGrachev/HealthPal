package com.fit.fitnessapp.ai.application.service;
import com.fit.fitnessapp.ai.domain.conversation.*;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.util.*;
@Component
public class ChatAnswerValidator {
    private static final Set<String> KINDS=Set.of("ANSWER","SUGGESTION","HYPOTHESIS","MISSING","QUESTION");
    public ChatAnswer validate(String raw,Set<String> allowed) {
        try {
            if(raw==null || raw.getBytes(StandardCharsets.UTF_8).length>65536)throw invalid();
            var tree=ChatJson.MAPPER.readTree(raw);
            if(!tree.isObject() || !tree.propertyNames().equals(Set.of("blocks","usedSourceAliases")))throw invalid();
            if(!tree.path("blocks").isArray() || !tree.path("usedSourceAliases").isArray())throw invalid();
            for(var node:tree.path("blocks")) {
                if(!node.isObject() || !node.propertyNames().equals(Set.of("kind","text","sourceAliases"))
                        || !node.path("kind").isString() || !node.path("text").isString() || !node.path("sourceAliases").isArray())throw invalid();
                for(var alias:node.path("sourceAliases"))if(!alias.isString())throw invalid();
            }
            for(var alias:tree.path("usedSourceAliases"))if(!alias.isString())throw invalid();
            var answer=ChatJson.read(raw,ChatAnswer.class);
            if(answer.blocks()==null || answer.blocks().isEmpty() || answer.blocks().size()>12 || answer.usedSourceAliases()==null)throw invalid();
            int length=0;var used=new HashSet<String>();
            for(var block:answer.blocks()){
                if(!KINDS.contains(block.kind()) || block.text()==null || block.text().isBlank() || block.sourceAliases()==null)throw invalid();
                if(new HashSet<>(block.sourceAliases()).size()!=block.sourceAliases().size() || !allowed.containsAll(block.sourceAliases()))throw invalid();
                length+=block.text().codePointCount(0,block.text().length());used.addAll(block.sourceAliases());
            }
            if(length>8000 || !used.equals(new HashSet<>(answer.usedSourceAliases()))
                    || used.size()!=answer.usedSourceAliases().size())throw invalid();
            return answer;
        } catch(RuntimeException e){throw invalid();}
    }
    private ChatException invalid(){return new ChatException("MODEL_OUTPUT_INVALID");}
}
