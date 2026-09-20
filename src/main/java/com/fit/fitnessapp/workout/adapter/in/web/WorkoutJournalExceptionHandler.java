package com.fit.fitnessapp.workout.adapter.in.web;

import com.fit.fitnessapp.workout.domain.WorkoutJournalFailure;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestControllerAdvice(assignableTypes = WorkoutJournalController.class) @Profile("local") @Order(-2)
public class WorkoutJournalExceptionHandler {
    @ExceptionHandler(WorkoutJournalFailure.class)
    public ResponseEntity<Map<String, Object>> failure(WorkoutJournalFailure failure) {
        String code = failure.code();
        int status = switch (code) {
            case "NOT_FOUND", "COMMAND_NOT_OBSERVED" -> 404;
            case "INVALID_REQUEST", "INVALID_PERIOD", "INVALID_DUPLICATE", "INVALID_IMPORT_FILE", "FUTURE_WORKOUT", "PERIOD_TOO_LARGE" -> 400;
            default -> 409;
        };
        return error(status, code, "Не удалось сохранить тренировку. Проверь данные и актуальную версию.");
    }
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> invalid(IllegalArgumentException failure) {
        return error(400, "INVALID_WORKOUT", "Проверь дату, упражнения, подходы и единицы измерения.");
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class, org.springframework.transaction.TransactionException.class})
    public ResponseEntity<Map<String, Object>> storage(Exception failure) {
        return error(503, "LOCAL_STORAGE_UNAVAILABLE", "Не удалось подтвердить сохранение в локальной базе.");
    }
    private ResponseEntity<Map<String, Object>> error(int status, String code, String message) {
        return ResponseEntity.status(status).body(Map.of("code", code, "status", status, "message", message));
    }
}
