package com.fit.fitnessapp.experiment.adapter.in.web;
import com.fit.fitnessapp.experiment.domain.PersonalGoalException;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import java.time.Clock;
@RestControllerAdvice(assignableTypes=PersonalGoalController.class) @Order(-2)
@org.springframework.context.annotation.Profile("local")
public class PersonalGoalExceptionHandler {
    private final Clock clock;public PersonalGoalExceptionHandler(Clock clock){this.clock=clock;}
    @ExceptionHandler(PersonalGoalException.class) public ResponseEntity<Map<String,Object>> state(PersonalGoalException e,HttpServletRequest r){
        int status=e.code().endsWith("_NOT_FOUND") || e.code().equals("COMMAND_NOT_OBSERVED")?404:e.code().startsWith("INVALID")?400:409;
        return ResponseEntity.status(status).body(error(e.code(),"Не удалось изменить цель. Проверь актуальную версию.",status,r.getRequestURI(),clock.instant()));
    }
    @ExceptionHandler({DataAccessException.class,TransactionException.class}) public ResponseEntity<Map<String,Object>> storage(Exception e,HttpServletRequest r){
        return ResponseEntity.status(503).body(error("LOCAL_STORAGE_UNAVAILABLE","Локальная база недоступна",503,r.getRequestURI(),clock.instant()));
    }
    private static Map<String,Object> error(String code,String message,int status,String path,java.time.Instant timestamp) { return Map.of("code",code,"message",message,"status",status,"path",path,"timestamp",timestamp,"fieldErrors",Map.of()); }
}
