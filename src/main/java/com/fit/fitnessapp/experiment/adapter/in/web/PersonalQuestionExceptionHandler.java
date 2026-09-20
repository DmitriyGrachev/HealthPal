package com.fit.fitnessapp.experiment.adapter.in.web;
import com.fit.fitnessapp.experiment.api.PersonalQuestionFailure;
import java.util.Map;
import java.time.Instant;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.core.annotation.Order;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
@RestControllerAdvice(assignableTypes={PersonalQuestionController.class,QuestionReviewController.class,TodayController.class}) @Order(-2)
@org.springframework.context.annotation.Profile("local")
public class PersonalQuestionExceptionHandler {
    public record ApiError(String code,String message,int status,String path,Instant timestamp,Map<String,String> fieldErrors) {
        static ApiError of(String code,String message,int status,String path,Instant timestamp){return new ApiError(code,message,status,path,timestamp,Map.of());}
    }
    private final Clock clock;
    public PersonalQuestionExceptionHandler(Clock clock){this.clock=clock;}
    @ExceptionHandler(PersonalQuestionFailure.class)
    public ResponseEntity<ApiError> state(PersonalQuestionFailure failure,HttpServletRequest request){
        String code=failure.code();
        int status=code.equals("NOT_FOUND") || code.equals("COMMAND_NOT_OBSERVED")?404:code.startsWith("INVALID")?400:409;
        return ResponseEntity.status(status).body(ApiError.of(code,"Не удалось сохранить вопрос или решение. Проверь актуальные сведения.",status,request.getRequestURI(),clock.instant()));
    }
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> invalid(IllegalArgumentException failure,HttpServletRequest request){
        return ResponseEntity.badRequest().body(ApiError.of("INVALID_REQUEST","Проверь поля формы.",400,request.getRequestURI(),clock.instant()));
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class,org.springframework.transaction.TransactionException.class})
    public ResponseEntity<ApiError> storage(Exception failure,HttpServletRequest request){
        return ResponseEntity.status(503).body(ApiError.of("LOCAL_STORAGE_UNAVAILABLE","Локальная база недоступна.",503,request.getRequestURI(),clock.instant()));
    }
}
