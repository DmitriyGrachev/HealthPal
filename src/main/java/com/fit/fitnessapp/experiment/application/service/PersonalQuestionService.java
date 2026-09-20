package com.fit.fitnessapp.experiment.application.service;
import com.fit.fitnessapp.experiment.application.port.in.*;
import com.fit.fitnessapp.experiment.application.port.out.*;
import com.fit.fitnessapp.experiment.api.*;
import com.fit.fitnessapp.experiment.domain.*;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Service
public class PersonalQuestionService implements PersonalQuestionUseCase {
    private static final String KIND="PERSONAL_QUESTION";
    private final InvestigationRepositoryPort investigations;private final PersonalQuestionRepositoryPort repository;
    private final PersonalQuestionQuery queries;private final QuestionContextAccess context;private final QuestionConversationAccess conversations;private final Clock clock;private final QuestionReviewRepositoryPort reviews;
    public PersonalQuestionService(InvestigationRepositoryPort investigations,PersonalQuestionRepositoryPort repository,PersonalQuestionQuery queries,
            QuestionContextAccess context,QuestionConversationAccess conversations,Clock clock,QuestionReviewRepositoryPort reviews){
        this.investigations=investigations;this.repository=repository;this.queries=queries;this.context=context;this.conversations=conversations;this.clock=clock;this.reviews=reviews;
    }
    @Override @Transactional public Receipt execute(Long owner,UUID epoch,Command c){
        if(c==null || c.commandId()==null || c.action()==null || c.expectedVersion()<0)throw new PersonalQuestionFailure("INVALID_REQUEST");
        if(!repository.lockOwner(owner,epoch))throw new PersonalQuestionFailure("NOT_FOUND");
        String fingerprint=QuestionJson.hash(c);var replay=repository.receipt(owner,KIND,c.commandId());
        if(replay.isPresent()){if(!replay.get().fingerprint().equals(fingerprint))throw new PersonalQuestionFailure("COMMAND_ID_REUSED");return replay.get().receipt();}
        var now=clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        Investigation question;long before;
        try {
            if(c.action()==Action.CREATE){
                if(c.questionId()!=null || c.expectedVersion()!=0)throw new PersonalQuestionFailure("INVALID_REQUEST");
                context.validate(owner,c.references());checkConversation(owner,c.conversationId());
                question=investigations.insert(Investigation.create(owner,c.title(),c.problemStatement(),clock));before=0;
            }else{
                question=investigations.findByUserIdAndId(owner,c.questionId()).orElseThrow(()->new PersonalQuestionFailure("NOT_FOUND"));
                before=question.aggregateVersion();if(before!=c.expectedVersion())throw new PersonalQuestionFailure("VERSION_CONFLICT");
                switch(c.action()){
                    case EDIT->{context.validate(owner,c.references());question.edit(c.title(),c.problemStatement(),before,clock);}
                    case RESOLVE->question.transitionTo(InvestigationStatus.RESOLVED,before,clock);
                    case REOPEN->question.transitionTo(InvestigationStatus.OPEN,before,clock);
                    case ARCHIVE->question.transitionTo(InvestigationStatus.ARCHIVED,before,clock);
                    case LINK_CONVERSATION->{if(c.conversationId()==null)throw new PersonalQuestionFailure("INVALID_REQUEST");checkConversation(owner,c.conversationId());question.edit(question.title(),question.problemStatement(),before,clock);}
                    default->throw new PersonalQuestionFailure("INVALID_REQUEST");
                }
                if(!investigations.update(owner,question,before))throw new PersonalQuestionFailure("VERSION_CONFLICT");
                if(c.action()==Action.ARCHIVE || c.action()==Action.RESOLVE)reviews.cancelForQuestion(owner,question.id(),now);
            }
        }catch(AggregateVersionConflictException failure){throw new PersonalQuestionFailure("VERSION_CONFLICT");}
        catch(InvalidTransitionException failure){throw new PersonalQuestionFailure("QUESTION_STATE_CONFLICT");}
        catch(IllegalArgumentException failure){throw new PersonalQuestionFailure("INVALID_REQUEST");}
        if(c.action()==Action.CREATE || c.action()==Action.EDIT)repository.replaceReferences(owner,question.id(),null,c.references(),now);
        if(c.conversationId()!=null && (c.action()==Action.CREATE || c.action()==Action.LINK_CONVERSATION))repository.linkConversation(owner,question.id(),c.conversationId(),now);
        var result=new Receipt(c.commandId(),c.action().name(),question.id(),before,question.aggregateVersion(),null,now);
        repository.record(owner,KIND,fingerprint,result);return result;
    }
    private void checkConversation(Long owner,UUID id){if(id!=null && !conversations.owned(owner,id))throw new PersonalQuestionFailure("NOT_FOUND");}
    @Override @Transactional(readOnly=true) public Optional<Receipt> receipt(Long owner,UUID id){return repository.receipt(owner,KIND,id).map(PersonalQuestionRepositoryPort.StoredReceipt::receipt);}
    @Override @Transactional(readOnly=true) public Details details(Long owner,Long id){
        var question=queries.find(owner,id).orElseThrow(()->new PersonalQuestionFailure("NOT_FOUND"));
        return new Details(question,queries.decisions(owner,id).stream().map(d->new DecisionDetails(d,context.read(owner,repository.references(owner,id,d.id())))).toList(),
                context.read(owner,repository.references(owner,id,null)),repository.conversations(owner,id));
    }
}
