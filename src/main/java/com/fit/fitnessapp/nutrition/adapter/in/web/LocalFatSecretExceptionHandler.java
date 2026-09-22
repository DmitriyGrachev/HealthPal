package com.fit.fitnessapp.nutrition.adapter.in.web;
import com.fit.fitnessapp.nutrition.domain.NutritionJournalFailure;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestControllerAdvice(assignableTypes=LocalFatSecretController.class) @Profile("local") @Order(-3)
public class LocalFatSecretExceptionHandler {
    @ExceptionHandler(NutritionJournalFailure.class) public ResponseEntity<Map<String,Object>> domain(NutritionJournalFailure ex){
        int status=switch(ex.code()){
            case "NOT_FOUND"->404;
            case "INVALID_SELECTION","INVALID_PERIOD"->400;
            case "FATSECRET_UNAVAILABLE","FATSECRET_RESPONSE_INVALID"->503;
            default->409;
        };
        return failure(status,ex.code());
    }
    @ExceptionHandler({IllegalArgumentException.class,org.springframework.http.converter.HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String,Object>> invalid(Exception ex){return failure(400,"INVALID_SELECTION");}
    @ExceptionHandler({org.springframework.dao.DataAccessException.class,org.springframework.transaction.TransactionException.class})
    public ResponseEntity<Map<String,Object>> storage(Exception ex){return failure(503,"LOCAL_STORAGE_UNAVAILABLE");}
    @ExceptionHandler(Exception.class) public ResponseEntity<Map<String,Object>> unavailable(Exception ex){return failure(503,"FATSECRET_UNAVAILABLE");}
    private ResponseEntity<Map<String,Object>> failure(int status,String code){return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("status",status,"code",code,"message","Не удалось получить или подтвердить данные источника."));}
}
