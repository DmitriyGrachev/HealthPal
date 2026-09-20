package com.fit.fitnessapp.knowledge.adapter.in.experiment;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.experiment.api.*;
import com.fit.fitnessapp.knowledge.application.port.out.PersonalContextEntryRepositoryPort;
import com.fit.fitnessapp.knowledge.application.port.in.ClaimUsageRecorder;
import com.fit.fitnessapp.knowledge.domain.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import java.time.*;
import java.util.*;

@Component
public class QuestionContextAccessAdapter implements QuestionContextAccess {
    private final PersonalContextEntryRepositoryPort entries;private final OwnerContextQuery owners;private final ClaimUsageRecorder usage;private final Clock clock;
    public QuestionContextAccessAdapter(PersonalContextEntryRepositoryPort entries,OwnerContextQuery owners,ClaimUsageRecorder usage,Clock clock){this.entries=entries;this.owners=owners;this.usage=usage;this.clock=clock;}
    @Transactional(propagation=Propagation.MANDATORY) public void validate(Long owner,List<QuestionContextReference> references){
        if(!entries.lockOwner(owner))throw new PersonalQuestionFailure("NOT_FOUND");
        var zone=ZoneId.of(owners.read(owner).timeZone());
        for(var ref:QuestionContextReference.canonical(references)){
            var entry=entries.find(owner,ref.entryId()).orElseThrow(()->new PersonalQuestionFailure("CONTEXT_CHANGED"));
            if(entry.version()!=ref.entryVersion())throw new PersonalQuestionFailure("CONTEXT_CHANGED");
            var segment=entry.segments().stream().filter(s->identity(ref,s)).findFirst().orElseThrow(()->new PersonalQuestionFailure("CONTEXT_CHANGED"));
            if(!matches(ref,segment,zone))throw new PersonalQuestionFailure("CONTEXT_CHANGED");
        }
    }
    @Transactional(propagation=Propagation.MANDATORY) public void record(Long owner,Long decision,List<QuestionContextReference> references){
        validate(owner,references);
        for(var ref:QuestionContextReference.canonical(references))usage.record(owner,ref.claimId(),ClaimUsagePurpose.QUESTION_DECISION,"question-decision:"+decision);
    }
    @Transactional(readOnly=true) public List<View> read(Long owner,List<QuestionContextReference> references){
        var zone=ZoneId.of(owners.read(owner).timeZone());
        return references.stream().map(ref->{
            var entry=entries.find(owner,ref.entryId());
            if(entry.isEmpty())return new View(ref,"Личные сведения",null,entries.forgotten(owner,ref.entryId())?"FORGOTTEN":"UNAVAILABLE");
            var segment=entries.revisions(owner,ref.entryId()).stream().filter(s->identity(ref,s)).findFirst();
            if(segment.isEmpty())return new View(ref,PersonalFactDefinition.of(entry.get().key()).label(),null,"UNAVAILABLE");
            boolean current=entry.get().version()==ref.entryVersion() && entry.get().segments().stream().anyMatch(s->identity(ref,s)) && matches(ref,segment.get(),zone);
            return new View(ref,PersonalFactDefinition.of(entry.get().key()).label(),segment.get().value(),current?"CURRENT":"CHANGED");
        }).toList();
    }
    private boolean identity(QuestionContextReference ref,PersonalEntrySegment segment){return ref.segmentId().equals(segment.id()) && ref.claimId().equals(segment.claimId()) && ref.sourceVersion()==segment.sourceVersion();}
    private boolean matches(QuestionContextReference ref,PersonalEntrySegment segment,ZoneId zone){
        if(ref.scope().equals("NOW"))return segment.appliesAt(clock.instant());
        return !ref.toDate().isAfter(LocalDate.now(clock.withZone(zone))) && segment.overlaps(ref.fromDate().atStartOfDay(zone).toInstant(),ref.toDate().plusDays(1).atStartOfDay(zone).toInstant());
    }
}
