package com.fit.fitnessapp.knowledge.application.service;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.knowledge.application.port.out.*;
import com.fit.fitnessapp.knowledge.context.*;
import com.fit.fitnessapp.knowledge.domain.PersonalContextException;
import com.fit.fitnessapp.experiment.query.PersonalGoalQuery;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

@Service
public class PersonalAnswerContextService implements PersonalAnswerContext {
    private final PersonalContextQuery context;
    private final OwnerContextQuery owners;
    private final KnowledgeClaimRepositoryPort claims;
    private final PersonalContextEntryRepositoryPort entries;
    private final PersonalGoalQuery goals;
    private final PersonalQuestionQuery questions;
    private final List<PersonalAnswerContributor> contributors;
    private static final JsonMapper JSON=JsonMapper.builder().build();
    public PersonalAnswerContextService(PersonalContextQuery context,OwnerContextQuery owners,KnowledgeClaimRepositoryPort claims,
            PersonalContextEntryRepositoryPort entries,PersonalGoalQuery goals,PersonalQuestionQuery questions,List<PersonalAnswerContributor> contributors) {
        this.context=context;this.owners=owners;this.claims=claims;this.entries=entries;this.goals=goals;this.questions=questions;
        this.contributors=List.copyOf(contributors);
    }
    @Override @Transactional(readOnly=true) public Prepared prepare(PersonalContextRequest request,int byteBudget) {
        if(request.purpose()!=ContextPurpose.PERSONAL_CHAT || request.includeLegacy() || request.scope()==PersonalContextRequest.Scope.AT
                || byteBudget<256 || byteBudget>20000)throw new PersonalContextException("INVALID_CONTEXT");
        var identity=owners.read(request.owner());var snapshot=context.assemble(request);
        if(!snapshot.readyForAnswer())throw new PersonalContextException("CONTEXT_TOO_LARGE");
        var data=new ArrayList<Map<String,Object>>();var refs=new ArrayList<PersonalAnswerManifest.Source>();
        int remaining=byteBudget;boolean omitted=snapshot.truncated();
        var ordered=new ArrayList<PersonalFactView>(snapshot.requiredConstraints());ordered.addAll(snapshot.facts());ordered.addAll(snapshot.events());
        // Goal and constraints are mandatory. Optional facts never crowd them out.
        int goalIndex=0;
        for(var goal:snapshot.goals()){
            String alias="G"+(++goalIndex);var item=goalData(alias,goal,snapshot);
            remaining-=size(item);data.add(item);
            refs.add(new PersonalAnswerManifest.Source(alias,"GOAL",null,null,goal.id(),0,goal.version(),null,hash(item)));
        }
        int factIndex=0;
        for(var fact:ordered){
            String alias="F"+(factIndex+1);var item=factData(alias,fact,snapshot);int size=size(item);
            boolean mandatory=fact.key().startsWith("constraint.");
            if(!mandatory && (size>remaining || refs.size()>=64)){omitted=true;continue;}
            if(size>remaining || refs.size()>=64)throw new PersonalContextException("CONTEXT_TOO_LARGE");
            var claim=claims.findByOwnerAndId(request.owner(),fact.claimId()).orElseThrow(()->new PersonalContextException("CONTEXT_CHANGED"));
            factIndex++;remaining-=size;data.add(item);
            refs.add(new PersonalAnswerManifest.Source(alias,"FACT",fact.entryId(),fact.segmentId(),fact.claimId(),fact.sourceVersion(),
                    claim.aggregateVersion(),claim.contentHash(),hash(item)));
        }
        if(remaining<0 || refs.size()>64)throw new PersonalContextException("CONTEXT_TOO_LARGE");
        if(request.scope()==PersonalContextRequest.Scope.NOW){
            var recent=questions.list(request.owner(),"RECENT",11);int questionIndex=0;
            for(var question:recent){
                String alias="Q"+(questionIndex+1);var item=questionData(alias,question);int cost=size(item);
                if(questionIndex==10 || cost>remaining || refs.size()>=64){omitted=true;continue;}
                questionIndex++;remaining-=cost;data.add(item);
                refs.add(new PersonalAnswerManifest.Source(alias,"QUESTION",null,null,question.id(),0,question.version(),null,hash(item)));
            }
        }
        int extraIndex=0;
        for(var contributor:contributors)for(var extra:contributor.items(request,snapshot.timeZone())){
            String alias="J"+(extraIndex+1);var item=new LinkedHashMap<String,Object>(extra.data());item.put("alias",alias);item.put("kind",extra.kind());
            int cost=size(item);if(cost>remaining || refs.size()>=64){omitted=true;continue;}
            remaining-=cost;extraIndex++;data.add(item);
            refs.add(new PersonalAnswerManifest.Source(alias,extra.kind(),null,null,extra.id(),0,extra.version(),hash(item),hash(item)));
        }
        var fingerprint=new LinkedHashMap<String,Object>();
        fingerprint.put("scope",request.scope());fingerprint.put("from",snapshot.fromDate());fingerprint.put("to",snapshot.toDate());
        fingerprint.put("zone",snapshot.timeZone());fingerprint.put("epoch",identity.lifecycleEpoch());fingerprint.put("policy",3);
        fingerprint.put("data",data);fingerprint.put("missing",snapshot.missingness());fingerprint.put("omitted",omitted);
        var manifest=new PersonalAnswerManifest(request.scope().name(),request.fromDate(),request.toDate(),snapshot.timeZone(),
                identity.lifecycleEpoch(),3,byteBudget,hash(fingerprint),List.copyOf(refs),snapshot.missingness(),snapshot.nextValidityBoundary(),omitted);
        return new Prepared(manifest,List.copyOf(data));
    }
    @Override @Transactional(readOnly=true) public boolean fresh(Long owner,PersonalAnswerManifest manifest) {
        if(manifest==null || manifest.policyVersion()!=3)return false;
        try {
            var identity=owners.read(owner);
            if(!identity.lifecycleEpoch().equals(manifest.ownerEpoch()) || !identity.timeZone().equals(manifest.timeZone()))return false;
            return manifest.fingerprint().equals(prepare(new PersonalContextRequest(owner,ContextPurpose.PERSONAL_CHAT,
                    PersonalContextRequest.Scope.valueOf(manifest.scope()),manifest.fromDate(),manifest.toDate(),null,false),manifest.byteBudget()).manifest().fingerprint());
        } catch(PersonalContextException | org.springframework.security.core.AuthenticationException e){return false;}
    }
    @Override @Transactional(readOnly=true) public Object source(Long owner,PersonalAnswerManifest manifest,String alias) {
        owners.read(owner);
        var ref=manifest.sources().stream().filter(s->s.alias().equals(alias)).findFirst().orElseThrow(()->new PersonalContextException("FACT_NOT_FOUND"));
        if(ref.kind().equals("FACT")){
            var entry=entries.find(owner,ref.entryId()).orElseThrow(()->new PersonalContextException("FACT_FORGOTTEN"));
            var revision=entries.revisions(owner,ref.entryId()).stream().filter(s->s.claimId().equals(ref.id())).findFirst()
                    .orElseThrow(()->new PersonalContextException("FACT_NOT_FOUND"));
            boolean changed=entry.segments().stream().noneMatch(s->Objects.equals(s.claimId(),ref.id()));
            return Map.of("kind","FACT","fact",PersonalContextReader.view(entry,revision),"changed",changed);
        }
        if(ref.kind().equals("QUESTION")){
            var question=questions.find(owner,ref.id()).orElseThrow(()->new PersonalContextException("FACT_NOT_FOUND"));
            return Map.of("kind","QUESTION","question",question,"changed",question.version()!=ref.version());
        }
        for(var contributor:contributors)if(contributor.supports(ref.kind())){
            var current=contributor.current(owner,ref);var item=new LinkedHashMap<String,Object>(current.data());item.put("alias",ref.alias());item.put("kind",current.kind());
            return Map.of("kind",ref.kind(),"data",current.data(),"changed",!hash(item).equals(ref.projectionHash()));
        }
        var goal=goals.all(owner).stream().filter(g->g.id().equals(ref.id())).findFirst()
                .orElseThrow(()->new PersonalContextException("FACT_NOT_FOUND"));
        return Map.of("kind","GOAL","goal",goal,"changed",goal.version()!=ref.version());
    }
    private Map<String,Object> questionData(String alias,PersonalQuestionQuery.Summary question){
        var item=new LinkedHashMap<String,Object>();item.put("alias",alias);item.put("kind","QUESTION");item.put("id",question.id());
        item.put("title",question.title());item.put("problemStatement",question.problemStatement());item.put("status",question.status());
        item.put("ownDecision",question.currentDecision());item.put("activeReview",question.activeReview());return item;
    }
    private Map<String,Object> factData(String alias,PersonalFactView fact,PersonalContextSnapshot snapshot){
        var item=new LinkedHashMap<String,Object>();item.put("alias",alias);item.put("kind","FACT");
        item.put("entry",fact.entryId());item.put("segment",fact.segmentId());item.put("key",fact.key());item.put("label",fact.label());item.put("value",fact.value());
        period(item,fact.validFrom(),fact.validUntil(),snapshot);return item;
    }
    private Map<String,Object> goalData(String alias,PersonalGoalQuery.GoalView goal,PersonalContextSnapshot snapshot){
        var item=new LinkedHashMap<String,Object>();item.put("alias",alias);item.put("kind","GOAL");item.put("id",goal.id());
        item.put("name",goal.name());item.put("type",goal.type());item.put("metric",goal.metric());item.put("minimum",goal.minimum());
        item.put("maximum",goal.maximum());item.put("unit",goal.unit());item.put("deadline",goal.deadline());item.put("startKnown",goal.startKnown());
        period(item,goal.validFrom(),goal.validUntil(),snapshot);return item;
    }
    private void period(Map<String,Object> item,Instant from,Instant until,PersonalContextSnapshot snapshot){
        if(snapshot.scope().equals("PERIOD")){
            var zone=ZoneId.of(snapshot.timeZone());var left=snapshot.fromDate().atStartOfDay(zone).toInstant();
            var right=snapshot.toDate().plusDays(1).atStartOfDay(zone).toInstant();
            item.put("validFrom",from==null || from.isBefore(left)?left:from);
            item.put("validUntil",until==null || until.isAfter(right)?right:until);
        } else {item.put("validFrom",from);item.put("validUntil",until);}
    }
    private static int size(Object value){return JSON.writeValueAsString(value).getBytes(StandardCharsets.UTF_8).length;}
    private static String hash(Object value){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsString(value).getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
    }
}
