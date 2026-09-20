package com.fit.fitnessapp.knowledge.application.service;
import com.fit.fitnessapp.knowledge.context.*;
import com.fit.fitnessapp.knowledge.application.port.in.ClaimUsageRecorder;
import com.fit.fitnessapp.knowledge.application.port.out.KnowledgeClaimRepositoryPort;
import com.fit.fitnessapp.knowledge.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.util.*;
@Service
public class PersonalAnswerUsageService implements PersonalAnswerUsage {
    private final PersonalAnswerContext contexts;
    private final KnowledgeClaimRepositoryPort claims;
    private final ClaimUsageRecorder usage;
    public PersonalAnswerUsageService(PersonalAnswerContext contexts,KnowledgeClaimRepositoryPort claims,ClaimUsageRecorder usage){
        this.contexts=contexts;this.claims=claims;this.usage=usage;
    }
    @Override @Transactional(propagation=Propagation.MANDATORY)
    public void validateAndRecord(Long owner,PersonalAnswerManifest manifest,Set<String> aliases,UUID turn){
        if(!claims.lockOwner(owner) || !contexts.fresh(owner,manifest))throw new PersonalContextException("CONTEXT_CHANGED");
        var allowed=new HashSet<String>();
        for(var ref:manifest.sources()){
            allowed.add(ref.alias());
            if(ref.kind().equals("FACT")){
                var claim=claims.findByOwnerAndId(owner,ref.id()).orElseThrow(()->new PersonalContextException("CONTEXT_CHANGED"));
                if(claim.aggregateVersion()!=ref.version() || !claim.contentHash().equals(ref.contentHash())
                        || claim.source().sourceVersion()!=ref.sourceVersion())throw new PersonalContextException("CONTEXT_CHANGED");
                if(aliases.contains(ref.alias()))usage.record(owner,ref.id(),ClaimUsagePurpose.AI_ANSWER,"chat-answer:"+turn);
            }
        }
        if(!allowed.containsAll(aliases))throw new PersonalContextException("CONTEXT_CHANGED");
    }
}
