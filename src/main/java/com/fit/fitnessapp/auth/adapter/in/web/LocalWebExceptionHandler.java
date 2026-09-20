package com.fit.fitnessapp.auth.adapter.in.web;

import com.fit.fitnessapp.auth.domain.LocalOperationException;
import com.fit.fitnessapp.exception.ApiError;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.*;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.*;
import java.time.Clock;

@RestControllerAdvice(assignableTypes = {WebSessionAuthController.class, PersonalSettingsController.class})
@Profile("local")
@Order(-1)
public class LocalWebExceptionHandler {
    private final Clock clock;
    public LocalWebExceptionHandler(Clock clock) { this.clock = clock; }
    @ExceptionHandler(LocalOperationException.class)
    public ResponseEntity<ApiError> state(LocalOperationException ex, HttpServletRequest req) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiError.of(ex.code(), ex.getMessage(), 409, req.getRequestURI(), clock.instant()));
    }
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ResponseEntity<ApiError> storage(Exception ex, HttpServletRequest req) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(ApiError.of("LOCAL_STORAGE_UNAVAILABLE",
                "Local storage is unavailable", 503, req.getRequestURI(), clock.instant()));
    }
}
