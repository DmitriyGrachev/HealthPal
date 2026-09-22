package com.fit.fitnessapp.nutrition.adapter.in.web;
import com.fit.fitnessapp.nutrition.domain.NutritionJournalFailure;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestControllerAdvice(assignableTypes = PersonalNutritionController.class) @Profile("local") @Order(-2)
public class PersonalNutritionExceptionHandler {
    @ExceptionHandler(NutritionJournalFailure.class) public ResponseEntity<Map<String,Object>> failure(NutritionJournalFailure ex) {
        int status = switch(ex.code()) {
            case "NOT_FOUND", "COMMAND_NOT_OBSERVED" -> 404;
            case "INVALID_NUTRITION", "INVALID_IMPORT", "INVALID_PERIOD", "PERIOD_TOO_LARGE", "FUTURE_MEAL" -> 400;
            default -> 409;
        };
        return error(status, ex.code(), "Проверь введённые данные и актуальность записи.");
    }
    @ExceptionHandler(IllegalArgumentException.class) public ResponseEntity<Map<String,Object>> invalid(IllegalArgumentException ex) {
        return error(400, "INVALID_NUTRITION", "Проверь дату, продукт, порцию, единицы и основание расчёта.");
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class, org.springframework.transaction.TransactionException.class})
    public ResponseEntity<Map<String,Object>> storage(Exception ex) { return error(503, "LOCAL_STORAGE_UNAVAILABLE", "Не удалось подтвердить сохранение в локальной базе."); }
    private ResponseEntity<Map<String,Object>> error(int status, String code, String message) { return ResponseEntity.status(status).body(Map.of("status",status,"code",code,"message",message)); }
}
