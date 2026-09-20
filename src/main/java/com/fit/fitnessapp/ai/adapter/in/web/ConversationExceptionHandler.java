package com.fit.fitnessapp.ai.adapter.in.web;
import com.fit.fitnessapp.ai.domain.conversation.ChatException;
import com.fit.fitnessapp.exception.ApiError;
import com.fit.fitnessapp.knowledge.context.PersonalContextFailure;
import com.fit.fitnessapp.experiment.application.port.in.PersonalGoalFailure;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.core.annotation.Order;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
@RestControllerAdvice(assignableTypes=ConversationController.class) @Order(-2)
@org.springframework.context.annotation.Profile("local")
public class ConversationExceptionHandler {
    private final Clock clock;
    public ConversationExceptionHandler(Clock clock){this.clock=clock;}
    @ExceptionHandler({ChatException.class,PersonalContextFailure.class,PersonalGoalFailure.class,com.fit.fitnessapp.experiment.api.PersonalQuestionFailure.class})
    public ResponseEntity<ApiError> state(RuntimeException failure,HttpServletRequest request){
        String code=failure instanceof ChatException e?e.code():failure instanceof PersonalContextFailure e?e.code():failure instanceof PersonalGoalFailure e?e.code():((com.fit.fitnessapp.experiment.api.PersonalQuestionFailure)failure).code();
        int status=switch(code){
            case "NOT_FOUND","FACT_NOT_FOUND","FACT_FORGOTTEN"->404;
            case "INVALID_REQUEST","INVALID_CONTEXT","INVALID_CURSOR","CONTEXT_TOO_LARGE"->400;
            case "CHAT_DISABLED","CHAT_CONFIG_INVALID","EXTERNAL_PROCESSING_DISABLED"->503;
            default->409;
        };
        return ResponseEntity.status(status).body(ApiError.of(code,code,status,request.getRequestURI(),clock.instant()));
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class,org.springframework.transaction.TransactionException.class})
    public ResponseEntity<ApiError> storage(Exception failure,HttpServletRequest request){
        return ResponseEntity.status(503).body(ApiError.of("LOCAL_STORAGE_UNAVAILABLE","Local storage is unavailable",503,request.getRequestURI(),clock.instant()));
    }
}
