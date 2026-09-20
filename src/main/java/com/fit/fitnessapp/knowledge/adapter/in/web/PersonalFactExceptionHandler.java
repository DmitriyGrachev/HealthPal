package com.fit.fitnessapp.knowledge.adapter.in.web;
import com.fit.fitnessapp.knowledge.domain.PersonalContextException;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import java.time.Clock;
import java.util.Set;
@RestControllerAdvice(assignableTypes={PersonalFactController.class,PersonalContextController.class}) @Order(-2)
@org.springframework.context.annotation.Profile("local")
public class PersonalFactExceptionHandler {
    private final Clock clock;public PersonalFactExceptionHandler(Clock clock){this.clock=clock;}
    @ExceptionHandler(PersonalContextException.class) public ResponseEntity<Map<String,Object>> state(PersonalContextException e,HttpServletRequest r) {
        int status=e.code().equals("FACT_FORGOTTEN")?410:e.code().endsWith("_NOT_FOUND") || e.code().equals("COMMAND_NOT_OBSERVED")?404:
                Set.of("VERSION_CONFLICT","PERIOD_OVERLAP","TIME_ZONE_CHANGED","COMMAND_ID_REUSED","UNDO_CONFLICT","NOTHING_TO_CHANGE","FACT_ALREADY_EXISTS").contains(e.code())?409:400;
        return ResponseEntity.status(status).body(error(e.code(),"Не удалось применить изменение. Проверь актуальную запись и даты.",status,r.getRequestURI(),clock.instant()));
    }
    @ExceptionHandler({DataAccessException.class,TransactionException.class}) public ResponseEntity<Map<String,Object>> storage(Exception e,HttpServletRequest r) {
        return ResponseEntity.status(503).body(error("LOCAL_STORAGE_UNAVAILABLE","Локальная база недоступна",503,r.getRequestURI(),clock.instant()));
    }
    private static Map<String,Object> error(String code,String message,int status,String path,java.time.Instant timestamp) { return Map.of("code",code,"message",message,"status",status,"path",path,"timestamp",timestamp,"fieldErrors",Map.of()); }
}
