package com.fit.fitnessapp.experiment.application.service;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.experiment.application.port.in.PersonalQuestionUseCase.Receipt;
import com.fit.fitnessapp.experiment.application.port.out.*;
import com.fit.fitnessapp.experiment.api.QuestionContextAccess;
import com.fit.fitnessapp.experiment.api.PersonalQuestionFailure;
import com.fit.fitnessapp.experiment.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
@Service
public class QuestionDecisionService implements QuestionDecisionUseCase {
    private static final String KIND="QUESTION_DECISION";
    private final InvestigationRepositoryPort investigations;private final PersonalQuestionRepositoryPort repository;private final QuestionDecisionRepositoryPort decisions;
    private final QuestionContextAccess context;private final OwnerContextQuery owners;private final Clock clock;
    public QuestionDecisionService(InvestigationRepositoryPort investigations,PersonalQuestionRepositoryPort repository,QuestionDecisionRepositoryPort decisions,
            QuestionContextAccess context,OwnerContextQuery owners,Clock clock){this.investigations=investigations;this.repository=repository;this.decisions=decisions;this.context=context;this.owners=owners;this.clock=clock;}
    @Override @Transactional public Receipt execute(Long owner,UUID epoch,Command c){
        if(c==null || c.commandId()==null || c.questionId()==null || c.expectedQuestionVersion()<0)throw new PersonalQuestionFailure("INVALID_REQUEST");
        if(!repository.lockOwner(owner,epoch))throw new PersonalQuestionFailure("NOT_FOUND");
        String fingerprint=QuestionJson.hash(c);var replay=repository.receipt(owner,KIND,c.commandId());
        if(replay.isPresent()){if(!replay.get().fingerprint().equals(fingerprint))throw new PersonalQuestionFailure("COMMAND_ID_REUSED");return replay.get().receipt();}
        var question=investigations.findByUserIdAndId(owner,c.questionId()).orElseThrow(()->new PersonalQuestionFailure("NOT_FOUND"));
        if(question.aggregateVersion()!=c.expectedQuestionVersion())throw new PersonalQuestionFailure("VERSION_CONFLICT");
        if(Set.of(InvestigationStatus.RESOLVED,InvestigationStatus.ARCHIVED).contains(question.status()))throw new PersonalQuestionFailure("QUESTION_STATE_CONFLICT");
        var current=decisions.latest(owner,c.questionId());
        if(!Objects.equals(current.map(QuestionDecision::id).orElse(null),c.expectedCurrentDecisionId()))throw new PersonalQuestionFailure("DECISION_CHANGED");
        var identity=owners.read(owner);var now=clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        if(c.decisionDate()==null || c.decisionDate().isAfter(LocalDate.now(clock.withZone(ZoneId.of(identity.timeZone())))))throw new PersonalQuestionFailure("INVALID_DECISION_DATE");
        context.validate(owner,c.references());
        QuestionDecision next;
        try {next=new QuestionDecision(null,owner,c.questionId(),c.actionKind(),c.actionText(),c.reason(),c.decisionDate(),identity.timeZone(),
                current.map(d->d.version()+1).orElse(1L),current.map(QuestionDecision::id).orElse(null),now);}
        catch(IllegalArgumentException invalid){throw new PersonalQuestionFailure("INVALID_REQUEST");}
        next=decisions.insert(next);
        question.edit(question.title(),question.problemStatement(),c.expectedQuestionVersion(),clock);
        if(!investigations.update(owner,question,c.expectedQuestionVersion()))throw new PersonalQuestionFailure("VERSION_CONFLICT");
        repository.replaceReferences(owner,question.id(),next.id(),c.references(),now);
        context.record(owner,next.id(),c.references());
        var result=new Receipt(c.commandId(),"DECIDE",question.id(),c.expectedQuestionVersion(),question.aggregateVersion(),next.id(),now);
        repository.record(owner,KIND,fingerprint,result);return result;
    }
    @Override @Transactional(readOnly=true) public Optional<Receipt> receipt(Long owner,UUID id){return repository.receipt(owner,KIND,id).map(PersonalQuestionRepositoryPort.StoredReceipt::receipt);}
}
