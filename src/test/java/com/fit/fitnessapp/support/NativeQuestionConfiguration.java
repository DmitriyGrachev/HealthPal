package com.fit.fitnessapp.support;
import com.fit.fitnessapp.experiment.application.service.*;
import com.fit.fitnessapp.experiment.adapter.out.persistence.*;
import org.springframework.context.annotation.*;
@Configuration(proxyBeanMethods=false) @org.springframework.boot.test.context.TestComponent
@Import({com.fit.fitnessapp.experiment.adapter.in.web.PersonalQuestionController.class,
        com.fit.fitnessapp.experiment.adapter.in.web.QuestionReviewController.class,
        com.fit.fitnessapp.experiment.adapter.in.web.TodayController.class,
        com.fit.fitnessapp.experiment.adapter.in.web.PersonalQuestionExceptionHandler.class,
        PersonalQuestionService.class,QuestionDecisionService.class,PersonalQuestionJdbcAdapter.class,QuestionDecisionJdbcAdapter.class,
        QuestionReviewService.class,QuestionReviewJdbcAdapter.class,TodayQueryService.class,
        com.fit.fitnessapp.knowledge.adapter.in.experiment.QuestionContextAccessAdapter.class,
        com.fit.fitnessapp.ai.adapter.out.QuestionConversationAccessAdapter.class})
public class NativeQuestionConfiguration {}
