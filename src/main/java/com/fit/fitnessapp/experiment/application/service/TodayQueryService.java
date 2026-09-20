package com.fit.fitnessapp.experiment.application.service;
import com.fit.fitnessapp.auth.OwnerContextQuery;
import com.fit.fitnessapp.experiment.query.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
@Service
public class TodayQueryService {
    private final QuestionReviewQuery reviews;private final PersonalQuestionQuery questions;private final OwnerContextQuery owners;private final Clock clock;
    public TodayQueryService(QuestionReviewQuery reviews,PersonalQuestionQuery questions,OwnerContextQuery owners,Clock clock){this.reviews=reviews;this.questions=questions;this.owners=owners;this.clock=clock;}
    public record Today(Instant asOf,String timeZone,QuestionReviewQuery.View dueReview,QuestionReviewQuery.View nextReview,PersonalQuestionQuery.Summary openQuestion,long scheduledCount) {}
    @Transactional(readOnly=true) public Today read(Long owner){
        var now=clock.instant();return new Today(now,owners.read(owner).timeZone(),reviews.next(owner,now,true).orElse(null),reviews.next(owner,now,false).orElse(null),
            questions.list(owner,"OPEN",1).stream().findFirst().orElse(null),reviews.scheduledCount(owner));
    }
}
