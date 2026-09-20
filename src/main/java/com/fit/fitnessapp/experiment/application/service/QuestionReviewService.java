package com.fit.fitnessapp.experiment.application.service;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.experiment.api.PersonalQuestionFailure;
import com.fit.fitnessapp.experiment.application.port.in.QuestionReviewUseCase;
import com.fit.fitnessapp.experiment.application.port.out.*;
import com.fit.fitnessapp.experiment.domain.*;
import com.fit.fitnessapp.experiment.query.PersonalQuestionQuery;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
@Service
public class QuestionReviewService implements QuestionReviewUseCase {
    private final QuestionReviewRepositoryPort reviews;private final PersonalQuestionRepositoryPort ownersLock;private final InvestigationRepositoryPort investigations;
    private final PersonalQuestionQuery questions;private final OwnerContextQuery owners;private final Clock clock;
    public QuestionReviewService(QuestionReviewRepositoryPort reviews,PersonalQuestionRepositoryPort ownersLock,InvestigationRepositoryPort investigations,
        PersonalQuestionQuery questions,OwnerContextQuery owners,Clock clock){this.reviews=reviews;this.ownersLock=ownersLock;this.investigations=investigations;this.questions=questions;this.owners=owners;this.clock=clock;}
    @Override @Transactional public Receipt execute(Long owner,UUID epoch,Command c){
        if(c==null || c.commandId()==null || c.action()==null || c.questionId()==null || c.expectedQuestionVersion()<0)throw new PersonalQuestionFailure("INVALID_REQUEST");
        if(!ownersLock.lockOwner(owner,epoch))throw new PersonalQuestionFailure("NOT_FOUND");
        String fingerprint=QuestionJson.hash(c);var prior=reviews.receipt(owner,c.commandId());
        if(prior.isPresent()){if(!fingerprint.equals(prior.get().fingerprint()))throw new PersonalQuestionFailure("COMMAND_ID_REUSED");return prior.get().receipt();}
        var question=investigations.findByUserIdAndId(owner,c.questionId()).orElseThrow(()->new PersonalQuestionFailure("NOT_FOUND"));
        if(question.aggregateVersion()!=c.expectedQuestionVersion())throw new PersonalQuestionFailure("VERSION_CONFLICT");
        if(Set.of(InvestigationStatus.RESOLVED,InvestigationStatus.ARCHIVED).contains(question.status()))throw new PersonalQuestionFailure("QUESTION_STATE_CONFLICT");
        QuestionReview result;long before;
        if(c.action()==Action.SCHEDULE){
            if(c.reviewId()!=null || c.expectedReviewVersion()!=null || c.resultNote()!=null)throw new PersonalQuestionFailure("INVALID_REQUEST");
            if(reviews.findActive(owner,c.questionId()).isPresent())throw new PersonalQuestionFailure("REVIEW_ALREADY_SCHEDULED");
            if(c.decisionId()!=null && questions.decisions(owner,c.questionId()).stream().noneMatch(d->d.id().equals(c.decisionId())))throw new PersonalQuestionFailure("NOT_FOUND");
            if(!Objects.equals(c.timeZone(),owners.read(owner).timeZone()))throw new PersonalQuestionFailure("TIME_ZONE_CHANGED");
            result=QuestionReview.schedule(owner,c.questionId(),c.decisionId(),QuestionReview.resolve(c.localDate(),c.localTime(),c.timeZone(),c.utcOffset()),clock);before=0;
        }else{
            var old=reviews.load(owner,c.reviewId()).filter(r->r.questionId().equals(c.questionId())).orElseThrow(()->new PersonalQuestionFailure("NOT_FOUND"));
            if(c.expectedReviewVersion()==null || c.decisionId()!=null)throw new PersonalQuestionFailure("INVALID_REQUEST");
            before=old.version();
            if(c.action()==Action.RESCHEDULE){
                if(!Objects.equals(c.timeZone(),old.schedule().timeZone()) || c.resultNote()!=null)throw new PersonalQuestionFailure("INVALID_REVIEW_TIME");
                result=old.reschedule(c.expectedReviewVersion(),QuestionReview.resolve(c.localDate(),c.localTime(),c.timeZone(),c.utcOffset()),clock);
            }else{
                if(c.localDate()!=null || c.localTime()!=null || c.timeZone()!=null || c.utcOffset()!=null || (c.action()==Action.CANCEL && c.resultNote()!=null))throw new PersonalQuestionFailure("INVALID_REQUEST");
                result=old.finish(c.expectedReviewVersion(),c.action()==Action.CANCEL?"CANCELLED":"COMPLETED",c.resultNote(),clock);
            }
        }
        // Keep row lock order question -> review, including legacy question transitions.
        question.edit(question.title(),question.problemStatement(),c.expectedQuestionVersion(),clock);
        if(!investigations.update(owner,question,c.expectedQuestionVersion()))throw new PersonalQuestionFailure("VERSION_CONFLICT");
        if(c.action()==Action.SCHEDULE)result=reviews.insert(result);
        else if(!reviews.update(result,before))throw new PersonalQuestionFailure("VERSION_CONFLICT");
        var receipt=new Receipt(c.commandId(),c.action().name(),c.questionId(),result.id(),before,result.version(),question.aggregateVersion(),clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        reviews.record(owner,fingerprint,receipt);return receipt;
    }
    @Override @Transactional(readOnly=true) public Optional<Receipt> receipt(Long owner,UUID id){return reviews.receipt(owner,id).map(QuestionReviewRepositoryPort.StoredReceipt::receipt);}
    @Override public TimeSelection resolveTime(LocalDate date,LocalTime time,String zone,String offset){var s=QuestionReview.resolve(date,time,zone,offset);return new TimeSelection(s.localDate(),s.localTime(),s.timeZone(),s.utcOffset(),s.dueAt());}
}
